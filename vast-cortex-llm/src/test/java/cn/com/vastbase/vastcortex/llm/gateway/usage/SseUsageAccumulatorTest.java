package cn.com.vastbase.vastcortex.llm.gateway.usage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseUsageAccumulatorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void picksUsageFromDataLineBeforeDone() {
        SseUsageAccumulator acc = new SseUsageAccumulator(objectMapper);
        String sse = ""
                + "data: {\"choices\":[{\"delta\":{\"content\":\"hi\"}}]}\n"
                + "data: {\"usage\":{\"prompt_tokens\":3,\"completion_tokens\":5,\"total_tokens\":8}}\n"
                + "data: [DONE]\n";
        byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
        acc.accept(bytes, 0, bytes.length);

        TokenUsage usage = acc.snapshot();
        assertEquals(3, usage.getPromptTokens());
        assertEquals(5, usage.getCompletionTokens());
        assertEquals(8, usage.getTotalTokens());
    }

    @Test
    void ignoresNonJsonDataLines() {
        SseUsageAccumulator acc = new SseUsageAccumulator(objectMapper);
        String sse = "data: not-json\n";
        byte[] bytes = sse.getBytes(StandardCharsets.UTF_8);
        acc.accept(bytes, 0, bytes.length);
        assertTrue(acc.snapshot().isEmpty());
    }
}
