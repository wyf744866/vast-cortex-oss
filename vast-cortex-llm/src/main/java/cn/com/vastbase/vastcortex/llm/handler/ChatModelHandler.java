package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.retry.support.RetryTemplate;
import org.springframework.stereotype.Component;

/**
 * Chat 模型 Handler：OpenAI 兼容协议构建 {@link ChatRuntime}，连通性探针 ping。
 */
@Component
public class ChatModelHandler extends AbstractOpenAiModelHandler {

    private static final Logger log = LoggerFactory.getLogger(ChatModelHandler.class);

    private static final String CONNECTIVITY_PROBE_PROMPT = "ping";
    private static final double DEFAULT_TEMPERATURE = 0.0d;

    public ChatModelHandler(LlmProperties llmProperties) {
        super(llmProperties);
    }

    @Override
    public ModelType type() {
        return ModelType.CHAT;
    }

    @Override
    public void validate(ModelConfig cfg) {
        if (cfg == null) {
            throw new VastCortexBadRequestException("chat model config is required");
        }
        ModelType type = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        if (type != ModelType.CHAT) {
            throw new VastCortexBadRequestException("ChatModelHandler expects modelType=chat, got " + type);
        }
        if (StringUtils.isBlank(cfg.getBaseUrl())) {
            throw new VastCortexBadRequestException("chat baseUrl is required");
        }
        if (StringUtils.isBlank(cfg.getModel())) {
            throw new VastCortexBadRequestException("chat model is required");
        }
        Integer window = cfg.getContextWindowTokens();
        if (window != null && (window < 1 || window > 10_000_000)) {
            throw new VastCortexBadRequestException(
                    "contextWindowTokens must be between 1 and 10000000");
        }
        UpstreamEndpoint.validateResolvable(cfg);
    }

    @Override
    public ModelRuntime build(ModelConfig config) {
        OpenAiApi api = buildOpenAiApi(config);
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .model(StringUtils.defaultString(config.getModel()))
                .temperature(config.getTemperature() == null ? DEFAULT_TEMPERATURE : config.getTemperature())
                .build();
        RetryTemplate retryTemplate = buildRetryTemplate(llmProperties().getChat().getRetry());
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .openAiApi(api)
                .defaultOptions(options)
                .retryTemplate(retryTemplate)
                .build();
        ChatClient chatClient = ChatClient.builder(chatModel).build();
        ModelConfig snapshot = config.copy();
        return new ChatRuntime(snapshot.getId(), snapshot.getName(), chatModel, chatClient, snapshot);
    }

    @Override
    public ModelRuntime verify(ModelRuntime runtime) {
        if (!(runtime instanceof ChatRuntime chat)) {
            throw new VastCortexBadRequestException("expected ChatRuntime, got " + runtime);
        }
        String url = UpstreamEndpoint.forChat(chat.configSnapshot()).fullUrl();
        ChatResponse response;
        try {
            response = chat.chatClient().prompt().user(CONNECTIVITY_PROBE_PROMPT).call().chatResponse();
        } catch (RuntimeException e) {
            String detail = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("chat probe failed: modelId={}, url={}, detail={}",
                    chat.modelId(), url, detail);
            throw new VastCortexException(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED,
                    "connectivity test failed for model " + chat.name() + ": " + detail, e);
        }
        requireSuccessfulChatProbe(chat.modelId(), chat.name(), url, response);
        return chat;
    }

    /**
     * 校验探针结果：拒绝空 {@link ChatResponse} / 空 choices / 空白 content。
     * <p>
     * Spring AI 在上游以 HTTP 2xx 返回 {@code {"error":...}}（如 New-API Invalid token）时
     * 往往不抛异常，而是返回空 choices；必须在此显式失败。
     */
    static void requireSuccessfulChatProbe(String modelName, ChatResponse response) {
        requireSuccessfulChatProbe(null, modelName, null, response);
    }

    static void requireSuccessfulChatProbe(String modelId,
                                           String modelName,
                                           String url,
                                           ChatResponse response) {
        if (response == null || response.getResults().isEmpty()
                || StringUtils.isBlank(response.getResult().getOutput().getText())) {
            log.warn("chat probe failed: modelId={}, url={}, detail={}, response={}",
                    modelId, url, EMPTY_UPSTREAM_HINT, response);
            throw new VastCortexException(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED,
                    "connectivity test failed for model " + modelName + ": " + EMPTY_UPSTREAM_HINT
                            + ", response=" + response);
        }
    }
}
