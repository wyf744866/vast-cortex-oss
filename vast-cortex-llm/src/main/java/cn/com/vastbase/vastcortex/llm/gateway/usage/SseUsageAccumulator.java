package cn.com.vastbase.vastcortex.llm.gateway.usage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 边转发 SSE 边扫描 {@code data:} 行，提取末尾或中途出现的 usage。
 */
public final class SseUsageAccumulator {

    private static final String DATA_PREFIX = "data:";
    private static final String DONE_MARKER = "[DONE]";
    private static final String USAGE_FIELD = TokenUsage.FIELD_USAGE;
    private static final String PROMPT_TOKENS = TokenUsage.FIELD_PROMPT_TOKENS;
    private static final String COMPLETION_TOKENS = TokenUsage.FIELD_COMPLETION_TOKENS;
    private static final String TOTAL_TOKENS = TokenUsage.FIELD_TOTAL_TOKENS;
    private static final int LINE_BUFFER_MAX_CHARS = 64 * 1024;

    private final ObjectMapper objectMapper;
    private final StringBuilder lineBuffer = new StringBuilder();
    private TokenUsage latest = TokenUsage.empty();

    public SseUsageAccumulator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void accept(byte[] chunk, int offset, int length) {
        if (chunk == null || length <= 0) {
            return;
        }
        for (int i = 0; i < length; i++) {
            char c = (char) (chunk[offset + i] & 0xFF);
            if (c == '\n') {
                consumeLine(lineBuffer.toString());
                lineBuffer.setLength(0);
                continue;
            }
            if (c == '\r') {
                continue;
            }
            if (lineBuffer.length() >= LINE_BUFFER_MAX_CHARS) {
                lineBuffer.setLength(0);
                continue;
            }
            lineBuffer.append(c);
        }
    }

    public TokenUsage snapshot() {
        return latest;
    }

    private void consumeLine(String rawLine) {
        String line = rawLine.trim();
        if (!line.startsWith(DATA_PREFIX)) {
            return;
        }
        String payload = line.substring(DATA_PREFIX.length()).trim();
        if (payload.isEmpty() || DONE_MARKER.equals(payload)) {
            return;
        }
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode usage = root.get(USAGE_FIELD);
            if (usage == null || !usage.isObject()) {
                return;
            }
            latest = new TokenUsage(
                    intOrNull(usage.get(PROMPT_TOKENS)),
                    intOrNull(usage.get(COMPLETION_TOKENS)),
                    intOrNull(usage.get(TOTAL_TOKENS)));
        } catch (Exception ignored) {
            // 非 JSON 的 data 行忽略
        }
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || !node.isNumber()) {
            return null;
        }
        return node.asInt();
    }
}
