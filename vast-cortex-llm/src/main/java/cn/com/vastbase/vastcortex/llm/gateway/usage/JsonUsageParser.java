package cn.com.vastbase.vastcortex.llm.gateway.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 从非流式 chat completions JSON 体解析 usage。
 */
public final class JsonUsageParser {

    private static final String USAGE_FIELD = TokenUsage.FIELD_USAGE;
    private static final String PROMPT_TOKENS = TokenUsage.FIELD_PROMPT_TOKENS;
    private static final String COMPLETION_TOKENS = TokenUsage.FIELD_COMPLETION_TOKENS;
    private static final String TOTAL_TOKENS = TokenUsage.FIELD_TOTAL_TOKENS;

    private JsonUsageParser() {
    }

    public static TokenUsage parse(ObjectMapper objectMapper, byte[] payload) {
        if (payload == null || payload.length == 0) {
            return TokenUsage.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode usage = root.get(USAGE_FIELD);
            if (usage == null || !usage.isObject()) {
                return TokenUsage.empty();
            }
            return new TokenUsage(
                    intOrNull(usage.get(PROMPT_TOKENS)),
                    intOrNull(usage.get(COMPLETION_TOKENS)),
                    intOrNull(usage.get(TOTAL_TOKENS)));
        } catch (Exception e) {
            return TokenUsage.empty();
        }
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || !node.isNumber()) {
            return null;
        }
        return node.asInt();
    }
}
