package cn.com.vastbase.vastcortex.agent.mcp;

import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.agentscope.core.tool.mcp.McpTool;
import io.modelcontextprotocol.spec.McpSchema;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 MCP SDK 2.1 的工具挂进共享 Toolkit。
 *
 * <p>已发布的 AgentScope（2.0.3 / 2.0.4 / 2.1.0-BETA1，2026-10-08 止 Maven Central 最新）
 * BOM 仍钉 {@code io.modelcontextprotocol.sdk:mcp:0.17.2}，
 * {@code Toolkit.registerMcpClient} 按 {@code Tool.inputSchema(): JsonSchema} 编译。
 * 平台 SDK 2.1.0 的同名方法返回 {@code Map}，直接调用会在 {@code tools/list} 之后抛
 * {@link NoSuchMethodError}，Reactor 不结束这次注册，{@code block} 会挂满超时。
 * 握手和列工具本身没有这个问题，这里只避开那一次错误的方法调用。
 * 工具名用远程原名，和 2.0.3 {@code registerMcpClient} 一样。
 *
 * <p>官方 {@code main}（{@code 2.1.0-SNAPSHOT}）已处理：BOM {@code mcp.version=2.1.0}，
 * 依赖拆成 {@code mcp-core} + {@code mcp-json-jackson2}，
 * {@code McpTool.convertMcpSchemaToParameters} 入参改为 {@code Map}。正式版尚未发布。
 * 升到包含该改动的 AgentScope 正式版后，删掉本类，{@code AgentMcpBinder.ensureOne}
 * 改回 {@code Toolkit.registerMcpClient}。
 */
final class McpSdkToolRegistrar {

    static final String SCHEMA_TYPE_OBJECT = "object";

    static final String SCHEMA_KEY_TYPE = "type";

    static final String SCHEMA_KEY_PROPERTIES = "properties";

    static final String SCHEMA_KEY_REQUIRED = "required";

    List<String> register(Toolkit toolkit, String clientName, McpClientWrapper wrapper, Duration timeout) {
        wrapper.initialize().block(timeout);
        List<McpSchema.Tool> tools = wrapper.listTools().block(timeout);
        List<String> registered = new ArrayList<>();
        if (tools == null || tools.isEmpty()) {
            return registered;
        }
        try {
            for (McpSchema.Tool tool : tools) {
                if (tool == null || tool.name() == null || tool.name().isBlank()) {
                    continue;
                }
                McpTool agentTool = toAgentTool(clientName, tool, wrapper);
                toolkit.registerAgentTool(agentTool);
                registered.add(agentTool.getName());
            }
            return registered;
        } catch (RuntimeException | Error e) {
            for (String toolName : registered) {
                toolkit.removeTool(toolName);
            }
            throw e;
        }
    }

    private static McpTool toAgentTool(String clientName, McpSchema.Tool tool, McpClientWrapper wrapper) {
        String description = tool.description() == null ? "" : tool.description();
        boolean readOnly = false;
        McpSchema.ToolAnnotations annotations = tool.annotations();
        if (annotations != null && Boolean.TRUE.equals(annotations.readOnlyHint())) {
            readOnly = true;
        }
        Map<String, Object> outputSchema = tool.outputSchema();
        return new McpTool(
                tool.name(),
                description,
                parametersFromInputSchema(tool.inputSchema()),
                outputSchema,
                wrapper,
                null,
                clientName,
                readOnly);
    }

    /**
     * MCP SDK 2.1 的 inputSchema 已是 JSON Schema Map，原样交给 AgentScope，缺省补成 object。
     */
    static Map<String, Object> parametersFromInputSchema(Map<String, Object> inputSchema) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        if (inputSchema == null || inputSchema.isEmpty()) {
            parameters.put(SCHEMA_KEY_TYPE, SCHEMA_TYPE_OBJECT);
            parameters.put(SCHEMA_KEY_PROPERTIES, new LinkedHashMap<String, Object>());
            parameters.put(SCHEMA_KEY_REQUIRED, new ArrayList<String>());
            return parameters;
        }
        parameters.putAll(inputSchema);
        Object typeNode = parameters.get(SCHEMA_KEY_TYPE);
        if (typeNode instanceof String text && !text.isBlank()) {
            parameters.put(SCHEMA_KEY_TYPE, text);
        } else {
            parameters.put(SCHEMA_KEY_TYPE, SCHEMA_TYPE_OBJECT);
        }
        if (!(parameters.get(SCHEMA_KEY_PROPERTIES) instanceof Map)) {
            parameters.put(SCHEMA_KEY_PROPERTIES, new LinkedHashMap<String, Object>());
        }
        if (!(parameters.get(SCHEMA_KEY_REQUIRED) instanceof List)) {
            parameters.put(SCHEMA_KEY_REQUIRED, new ArrayList<String>());
        }
        return parameters;
    }
}
