package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/**
 * OpenAI 兼容协议 Handler 的公共基类：统一管理 HTTP 超时、RestClient 构建、OpenAiApi 装配与重试模板。
 * 类型相关的校验、激活键、模型构建与连通性探针仍由子类实现。
 */
public abstract class AbstractOpenAiModelHandler implements ModelTypeHandler {

    /** 上游以 HTTP 2xx 返回 error JSON 时，Spring AI 常吞异常并给出空结果；探针据此显式失败。 */
    static final String EMPTY_UPSTREAM_HINT =
            "empty upstream result (possible error body with HTTP 2xx, e.g. Invalid token)";

    /** absolute 时未使用的另一侧 path 占位（OpenAiApi 两侧 path 均要求非空）。 */
    private static final String UNUSED_COMPLETIONS_PATH = "/chat/completions";
    private static final String UNUSED_EMBEDDINGS_PATH = "/embeddings";

    private final LlmProperties llmProperties;

    protected AbstractOpenAiModelHandler(LlmProperties llmProperties) {
        this.llmProperties = llmProperties;
    }

    protected LlmProperties llmProperties() {
        return llmProperties;
    }

    /**
     * 按 {@link LlmProperties.Retry} 构建 Spring AI 可注入的 {@link RetryTemplate}。
     * 仅 5xx / 网络（Transient / ResourceAccess）可重试。
     */
    protected static RetryTemplate buildRetryTemplate(LlmProperties.Retry retryProps) {
        return RetryTemplate.builder()
                .maxAttempts(retryProps.getMaxAttempts())
                .retryOn(TransientAiException.class)
                .retryOn(ResourceAccessException.class)
                .exponentialBackoff(
                        retryProps.getInitialInterval(),
                        retryProps.getMultiplier(),
                        retryProps.getMaxInterval())
                .build();
    }

    /**
     * 构建带统一超时的 {@link OpenAiApi}：按 {@link UpstreamEndpoint} 解析 origin + path。
     */
    protected OpenAiApi buildOpenAiApi(ModelConfig config) {
        Duration connectTimeout = llmProperties.getConnectTimeout();
        Duration readTimeout = llmProperties.getReadTimeout();
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout((int) connectTimeout.toMillis());
        requestFactory.setReadTimeout((int) readTimeout.toMillis());
        RestClient.Builder restClientBuilder = RestClient.builder().requestFactory(requestFactory);
        applyExtraHeaders(restClientBuilder, config.getHeaders());

        PathStyle pathStyle = config.getPathStyle() == null ? PathStyle.AUTO : config.getPathStyle();
        ModelType type = config.getModelType() == null ? ModelType.CHAT : config.getModelType();
        UpstreamEndpoint.Parts parts = UpstreamEndpoint.forType(config, type);

        String completionsPath;
        String embeddingsPath;
        if (type == ModelType.EMBEDDING) {
            embeddingsPath = parts.path();
            // OpenAiApi 两侧 path 均要求非空；absolute 时另一侧用占位，否则按同 baseUrl 解析 chat path
            completionsPath = pathStyle.isAbsolute()
                    ? UNUSED_COMPLETIONS_PATH
                    : UpstreamEndpoint.forChat(config).path();
        } else {
            completionsPath = parts.path();
            embeddingsPath = pathStyle.isAbsolute()
                    ? UNUSED_EMBEDDINGS_PATH
                    : UpstreamEndpoint.forEmbedding(config).path();
        }

        return OpenAiApi.builder()
                .baseUrl(parts.origin())
                .apiKey(StringUtils.defaultString(config.getApiKey()))
                .restClientBuilder(restClientBuilder)
                .completionsPath(completionsPath)
                .embeddingsPath(embeddingsPath)
                .build();
    }

    private static void applyExtraHeaders(RestClient.Builder builder, Map<String, String> headers) {
        for (Map.Entry<String, String> entry :
                ProviderHeaders.sanitizeForOutbound(headers).entrySet()) {
            builder.defaultHeader(entry.getKey(), entry.getValue());
        }
    }
}
