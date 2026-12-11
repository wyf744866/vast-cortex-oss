package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.MetadataMode;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

import java.util.NoSuchElementException;

/**
 * Embedding 模型 Handler：构建 {@link EmbeddingRuntime} 并做 embeddings 端点连通性探针。
 */
@Component
public class EmbeddingModelHandler extends AbstractOpenAiModelHandler {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingModelHandler.class);

    private static final String PROBE_TEXT = "ping";

    /** dimensions 合法上限；不设下限（小众模型可低于常见值），下界仅排除 0/负数。 */
    private static final int MAX_DIMENSIONS = 8192;

    public EmbeddingModelHandler(LlmProperties llmProperties) {
        super(llmProperties);
    }

    @Override
    public ModelType type() {
        return ModelType.EMBEDDING;
    }

    @Override
    public void validate(ModelConfig cfg) {
        if (cfg == null) {
            throw new VastCortexBadRequestException("embedding model config is required");
        }
        if (cfg.getModelType() != ModelType.EMBEDDING) {
            throw new VastCortexBadRequestException(
                    "EmbeddingModelHandler expects modelType=embedding, got " + cfg.getModelType());
        }
        if (StringUtils.isBlank(cfg.getBaseUrl())) {
            throw new VastCortexBadRequestException("embedding baseUrl is required");
        }
        if (StringUtils.isBlank(cfg.getModel())) {
            throw new VastCortexBadRequestException("embedding model is required");
        }
        if (cfg.getDimensions() != null
                && (cfg.getDimensions() <= 0 || cfg.getDimensions() > MAX_DIMENSIONS)) {
            throw new VastCortexBadRequestException(
                    "embedding dimensions must be in (0, " + MAX_DIMENSIONS + "], got "
                            + cfg.getDimensions() + "; leave null to use the model default");
        }
        UpstreamEndpoint.validateResolvable(cfg);
    }

    @Override
    public ModelRuntime build(ModelConfig config) {
        OpenAiApi api = buildOpenAiApi(config);

        OpenAiEmbeddingOptions.Builder optionsBuilder = OpenAiEmbeddingOptions.builder()
                .model(StringUtils.defaultString(config.getModel()));
        // 仅透传用户显式配置的 dimensions；未配置则不带该参数，避免不支持 matryoshka 的模型报 400
        if (config.getDimensions() != null && config.getDimensions() > 0) {
            optionsBuilder.dimensions(config.getDimensions());
        }
        RetryTemplate retryTemplate = buildRetryTemplate(llmProperties().getEmbedding().getRetry());
        OpenAiEmbeddingModel embeddingModel = new OpenAiEmbeddingModel(
                api, MetadataMode.EMBED, optionsBuilder.build(), retryTemplate);

        ModelConfig snapshot = config.copy();
        return new EmbeddingRuntime(
                snapshot.getId(),
                snapshot.getName(),
                embeddingModel,
                snapshot,
                snapshot.getDimensions());
    }

    @Override
    public ModelRuntime verify(ModelRuntime runtime) {
        if (!(runtime instanceof EmbeddingRuntime embedding)) {
            throw new VastCortexBadRequestException("expected EmbeddingRuntime, got " + runtime);
        }
        String url = UpstreamEndpoint.forEmbedding(embedding.configSnapshot()).fullUrl();
        try {
            float[] vector = embedding.embeddingModel().embed(PROBE_TEXT);
            Integer dim = embedding.dimensions();
            if (dim == null || dim <= 0) {
                dim = vector.length;
            }
            // 探测到的维度只放进 runtime，不回写 configSnapshot（保持「未配置就不落库/不透传」）
            return new EmbeddingRuntime(
                    embedding.modelId(),
                    embedding.name(),
                    embedding.embeddingModel(),
                    embedding.configSnapshot().copy(),
                    dim);
        } catch (RuntimeException e) {
            // 上游以 HTTP 2xx 返回 error JSON 时 data 为空或缺失，embed() 只抛出
            // NoSuchElementException / NullPointerException，须换成明确的「上游返回空结果」描述
            String detail;
            if (e instanceof NoSuchElementException || e instanceof NullPointerException) {
                detail = EMPTY_UPSTREAM_HINT;
            } else if (e.getMessage() == null) {
                detail = e.getClass().getSimpleName();
            } else {
                detail = e.getMessage();
            }
            log.warn("embedding probe failed: modelId={}, url={}, detail={}",
                    embedding.modelId(), url, detail);
            throw new VastCortexException(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED,
                    "embedding connectivity test failed for model " + embedding.name()
                            + ": " + detail, e);
        }
    }
}
