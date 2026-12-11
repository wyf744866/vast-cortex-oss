package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import io.agentscope.extensions.model.openai.exception.BadRequestException;
import io.agentscope.extensions.model.openai.exception.InternalServerException;
import io.agentscope.extensions.model.openai.exception.RateLimitException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 超时判定与模型侧不可用升级（TransientAiException / ModelHttpException）。 */
class LlmFailureMessagesTest {

    private final LlmFailureMessages messages = new LlmFailureMessages(llmProperties());

    private static LlmProperties llmProperties() {
        LlmProperties properties = new LlmProperties();
        properties.setReadTimeout(Duration.ofMinutes(5));
        properties.setConnectTimeout(Duration.ofSeconds(10));
        return properties;
    }

    @Test
    void socketTimeoutCauseIsTimeout() {
        assertTrue(messages.isTimeout(new ResourceAccessException(
                "I/O error", new SocketTimeoutException("Read timed out"))));
        assertTrue(messages.isTimeout(new SocketTimeoutException("connect timed out")));
    }

    @Test
    void resourceAccessMessageHintIsTimeout() {
        ResourceAccessException withHint = new ResourceAccessException(
                "I/O error on POST request for \"http://example/v1/chat/completions\": Read timed out");
        assertTrue(messages.isTimeout(withHint));
        assertTrue(messages.isTimeout(new IllegalStateException("wrap", withHint)));
        assertFalse(messages.isTimeout(new ResourceAccessException("I/O error")));
    }

    @Test
    void nonTimeoutFailuresAreNotTimeout() {
        assertFalse(messages.isTimeout(new TransientAiException("503 - unavailable")));
        assertFalse(messages.isTimeout(new IllegalStateException("upstream boom")));
        assertFalse(messages.isTimeout(null));
    }

    @Test
    void transientAiExceptionEscalates() {
        assertThrows(VastCortexLLMUnavailableException.class, () ->
                messages.rethrowIfTransientUnavailable(
                        new TransientAiException("503 - mock LLM unavailable")));
    }

    @Test
    void agentscope503EscalatesToUnavailable() {
        InternalServerException upstream = new InternalServerException(
                "OpenAI API request failed with status 503 | upstream", 503, null, null);
        VastCortexLLMUnavailableException e = assertThrows(VastCortexLLMUnavailableException.class, () ->
                messages.rethrowIfTransientUnavailable(new RuntimeException("wrap", upstream)));
        assertTrue(e.getMessage().contains("503"));
    }

    @Test
    void agentscope400ConfigRejectEscalates() {
        BadRequestException upstream = new BadRequestException(
                "OpenAI API request failed with status 400 | Unsupported parameter",
                null, null);
        VastCortexLLMUnavailableException e = assertThrows(VastCortexLLMUnavailableException.class, () ->
                messages.rethrowIfTransientUnavailable(upstream));
        assertTrue(e.getMessage().contains("400"));
        assertTrue(e.getMessage().contains("config/param mismatch"));
    }

    @Test
    void agentscope429StaysPerObject() {
        assertDoesNotThrow(() -> messages.rethrowIfTransientUnavailable(
                new RateLimitException("rate limited", null, null)));
    }
}
