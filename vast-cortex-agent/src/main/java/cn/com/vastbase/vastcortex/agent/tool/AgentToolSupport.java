package cn.com.vastbase.vastcortex.agent.tool;

import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.ToolCallParam;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * AgentTool 共用支撑：会话模型选择、参数 schema、文本结果块。
 */
public final class AgentToolSupport {

    private AgentToolSupport() {
    }

    public static ChatModelSelection selectionFrom(ToolCallParam param) {
        if (param == null) {
            return ChatModelSelection.SYSTEM_DEFAULT;
        }
        RuntimeContext runtimeContext = param.getRuntimeContext();
        if (runtimeContext == null) {
            return ChatModelSelection.SYSTEM_DEFAULT;
        }
        Object value = runtimeContext.get(ChatModelSelection.class);
        if (value instanceof ChatModelSelection sel) {
            return sel;
        }
        return ChatModelSelection.SYSTEM_DEFAULT;
    }

    public static ToolResultBlock textResult(String text) {
        return new ToolResultBlock(null, null, List.of(TextBlock.builder().text(text).build()), Map.of());
    }

    public static Map<String, Object> stringParam(String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "string");
        schema.put("description", description);
        return schema;
    }

    public static Map<String, Object> enumParam(String description, List<String> values) {
        Map<String, Object> schema = stringParam(description);
        schema.put("enum", values);
        return schema;
    }

    public static Map<String, Object> booleanParam(String description) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "boolean");
        schema.put("description", description);
        return schema;
    }

    public static String stringValue(Object raw) {
        if (raw == null) {
            return "";
        }
        return raw.toString().trim();
    }

    public static Optional<Boolean> booleanValue(Object raw) {
        if (raw == null) {
            return Optional.empty();
        }
        if (raw instanceof Boolean b) {
            return Optional.of(b);
        }
        String text = raw.toString().trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        if ("true".equalsIgnoreCase(text)) {
            return Optional.of(Boolean.TRUE);
        }
        if ("false".equalsIgnoreCase(text)) {
            return Optional.of(Boolean.FALSE);
        }
        return Optional.empty();
    }

    public static String nullToEmpty(String value) {
        if (value == null) {
            return "";
        }
        return value;
    }
}
