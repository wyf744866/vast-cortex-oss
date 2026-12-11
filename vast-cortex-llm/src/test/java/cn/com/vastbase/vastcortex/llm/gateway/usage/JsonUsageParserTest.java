package cn.com.vastbase.vastcortex.llm.gateway.usage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonUsageParserTest {

    @Test
    void parsesUsageObject() {
        ObjectMapper mapper = new ObjectMapper();
        byte[] body = "{\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":2,\"total_tokens\":3}}"
                .getBytes(StandardCharsets.UTF_8);
        TokenUsage usage = JsonUsageParser.parse(mapper, body);
        assertEquals(1, usage.getPromptTokens());
        assertEquals(2, usage.getCompletionTokens());
        assertEquals(3, usage.getTotalTokens());
    }

    @Test
    void emptyWhenMissing() {
        ObjectMapper mapper = new ObjectMapper();
        assertTrue(JsonUsageParser.parse(mapper, "{}".getBytes(StandardCharsets.UTF_8)).isEmpty());
        assertTrue(JsonUsageParser.parse(mapper, new byte[0]).isEmpty());
    }
}
