package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.retry.NonTransientAiException;

import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 连通性探针结果校验：覆盖上游 HTTP 2xx + error JSON 被 Spring AI 吞掉后的空响应场景。
 */
class ConnectivityProbeValidationTest {

    private static final String MODEL_NAME = "m1";

    @Test
    void chatProbeRejectsNullResponse() {
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> ChatModelHandler.requireSuccessfulChatProbe(MODEL_NAME, null));
        assertEquals(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains(AbstractOpenAiModelHandler.EMPTY_UPSTREAM_HINT));
    }

    @Test
    void chatProbeRejectsEmptyChoices() {
        // 模拟 Spring AI：上游 Invalid token 且 HTTP 2xx 时返回空 ChatResponse
        ChatResponse empty = new ChatResponse(List.of());
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> ChatModelHandler.requireSuccessfulChatProbe(MODEL_NAME, empty));
        assertEquals(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains(AbstractOpenAiModelHandler.EMPTY_UPSTREAM_HINT));
    }

    @Test
    void chatProbeRejectsBlankContent() {
        ChatResponse blank = new ChatResponse(List.of(new Generation(new AssistantMessage("  "))));
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> ChatModelHandler.requireSuccessfulChatProbe(MODEL_NAME, blank));
        assertEquals(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED, ex.getErrorCode());
    }

    @Test
    void chatProbeAcceptsNonBlankContent() {
        ChatResponse ok = new ChatResponse(List.of(new Generation(new AssistantMessage("pong"))));
        assertDoesNotThrow(() -> ChatModelHandler.requireSuccessfulChatProbe(MODEL_NAME, ok));
    }

    /** data 为空时 Spring AI 的 embed() 抛 NoSuchElementException，需换成「上游返回空」描述。 */
    @Test
    void embeddingProbeDescribesEmptyDataAsEmptyUpstream() {
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> verifyEmbeddingProbe(new NoSuchElementException()));
        assertEquals(VastCortexErrorCode.LLM_CONNECTIVITY_FAILED, ex.getErrorCode());
        assertTrue(ex.getMessage().contains(AbstractOpenAiModelHandler.EMPTY_UPSTREAM_HINT));
    }

    /** data 缺失时抛 NPE，同样需换成「上游返回空」描述。 */
    @Test
    void embeddingProbeDescribesMissingDataAsEmptyUpstream() {
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> verifyEmbeddingProbe(new NullPointerException("Cannot invoke \"...\"")));
        assertTrue(ex.getMessage().contains(AbstractOpenAiModelHandler.EMPTY_UPSTREAM_HINT));
    }

    /** 其他异常保留原始信息，不被「上游返回空」覆盖。 */
    @Test
    void embeddingProbeKeepsOriginalMessageForOtherFailures() {
        VastCortexException ex = assertThrows(VastCortexException.class,
                () -> verifyEmbeddingProbe(new NonTransientAiException("401 - Invalid token")));
        assertTrue(ex.getMessage().contains("401 - Invalid token"));
        assertFalse(ex.getMessage().contains(AbstractOpenAiModelHandler.EMPTY_UPSTREAM_HINT));
    }

    private static void verifyEmbeddingProbe(RuntimeException probeFailure) {
        EmbeddingModel embeddingModel = mock(EmbeddingModel.class);
        when(embeddingModel.embed(anyString())).thenThrow(probeFailure);
        ModelConfig config = new ModelConfig(MODEL_NAME, MODEL_NAME, ModelType.EMBEDDING,
                "https://example.test", "sk", "bge-m3", null, null);
        EmbeddingRuntime runtime = new EmbeddingRuntime(MODEL_NAME, MODEL_NAME, embeddingModel, config, null);
        new EmbeddingModelHandler(new LlmProperties()).verify(runtime);
    }

    /** dimensions 显式配置时必须在合法范围内；0/负数/超上限都应在登记期拒绝，不等到探针才失败。 */
    @Test
    void embeddingValidateRejectsOutOfRangeDimensions() {
        EmbeddingModelHandler handler = new EmbeddingModelHandler(new LlmProperties());
        for (int bad : new int[] {0, -1, 8193}) {
            VastCortexBadRequestException ex = assertThrows(VastCortexBadRequestException.class,
                    () -> handler.validate(embeddingConfigWithDimensions(bad)));
            assertTrue(ex.getMessage().contains("embedding dimensions must be in"));
        }
    }

    /** 合法值与未配置（null，走模型默认）都应放行。 */
    @Test
    void embeddingValidateAcceptsNullAndValidDimensions() {
        EmbeddingModelHandler handler = new EmbeddingModelHandler(new LlmProperties());
        assertDoesNotThrow(() -> handler.validate(embeddingConfigWithDimensions(null)));
        assertDoesNotThrow(() -> handler.validate(embeddingConfigWithDimensions(1)));
        assertDoesNotThrow(() -> handler.validate(embeddingConfigWithDimensions(8192)));
    }

    /** 本地模型等可不填 apiKey。 */
    @Test
    void validateAcceptsBlankApiKey() {
        ChatModelHandler chat = new ChatModelHandler(new LlmProperties());
        ModelConfig chatCfg = new ModelConfig("c1", "c1", ModelType.CHAT,
                "https://example.test", "", "m", 0.0, null);
        assertDoesNotThrow(() -> chat.validate(chatCfg));

        EmbeddingModelHandler embedding = new EmbeddingModelHandler(new LlmProperties());
        ModelConfig embCfg = new ModelConfig("e1", "e1", ModelType.EMBEDDING,
                "https://example.test", null, "bge-m3", null, null);
        assertDoesNotThrow(() -> embedding.validate(embCfg));
    }

    @Test
    void validateAcceptsAbsoluteBareOrigin() {
        EmbeddingModelHandler embedding = new EmbeddingModelHandler(new LlmProperties());
        ModelConfig embCfg = new ModelConfig("e1", "e1", ModelType.EMBEDDING,
                "http://172.16.107.21:8001", "sk", "bge-m3", null, null);
        embCfg.setPathStyle(cn.com.vastbase.vastcortex.llm.model.PathStyle.ABSOLUTE);
        assertDoesNotThrow(() -> embedding.validate(embCfg));
    }

    @Test
    void validateRejectsAbsoluteRelativeUrl() {
        ChatModelHandler chat = new ChatModelHandler(new LlmProperties());
        ModelConfig chatCfg = new ModelConfig("c1", "c1", ModelType.CHAT,
                "v1/chat/completions", "sk", "m", 0.0, null);
        chatCfg.setPathStyle(cn.com.vastbase.vastcortex.llm.model.PathStyle.ABSOLUTE);
        assertThrows(VastCortexBadRequestException.class, () -> chat.validate(chatCfg));
    }

    private static ModelConfig embeddingConfigWithDimensions(Integer dimensions) {
        ModelConfig config = new ModelConfig("e1", "e1", ModelType.EMBEDDING,
                "https://example.test", "sk", "bge-m3", null, dimensions);
        return config;
    }
}
