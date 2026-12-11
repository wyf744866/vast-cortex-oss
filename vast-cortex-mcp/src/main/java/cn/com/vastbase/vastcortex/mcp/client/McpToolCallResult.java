package cn.com.vastbase.vastcortex.mcp.client;

/**
 * MCP {@code tools/call} 结果：用 {@link Kind} 区分成功 / 工具错误 / HTTP / JSON-RPC / 传输失败。
 */
public final class McpToolCallResult {

    public enum Kind {
        OK,
        TOOL_ERROR,
        HTTP_ERROR,
        JSON_RPC_ERROR,
        TRANSPORT_ERROR
    }

    private final Kind kind;
    private final String textContent;
    private final String errorMessage;
    private final int httpStatus;
    private final boolean sessionMiss;

    private McpToolCallResult(Kind kind,
                              String textContent,
                              String errorMessage,
                              int httpStatus,
                              boolean sessionMiss) {
        this.kind = kind;
        this.textContent = textContent;
        this.errorMessage = errorMessage;
        this.httpStatus = httpStatus;
        this.sessionMiss = sessionMiss;
    }

    public static McpToolCallResult success(String textContent) {
        return new McpToolCallResult(Kind.OK, textContent, null, 0, false);
    }

    public static McpToolCallResult toolError(String textContent) {
        return new McpToolCallResult(Kind.TOOL_ERROR, textContent, textContent, 0, false);
    }

    public static McpToolCallResult httpFailure(int httpStatus, String message) {
        return httpFailure(httpStatus, message, false);
    }

    public static McpToolCallResult httpFailure(int httpStatus, String message, boolean sessionMiss) {
        return new McpToolCallResult(Kind.HTTP_ERROR, null, message, httpStatus, sessionMiss);
    }

    public static McpToolCallResult jsonRpcFailure(String message) {
        return jsonRpcFailure(message, false);
    }

    public static McpToolCallResult jsonRpcFailure(String message, boolean sessionMiss) {
        return new McpToolCallResult(Kind.JSON_RPC_ERROR, null, message, 0, sessionMiss);
    }

    public static McpToolCallResult transportFailure(String message) {
        return new McpToolCallResult(Kind.TRANSPORT_ERROR, null, message, 0, false);
    }

    public Kind getKind() {
        return kind;
    }

    public boolean isOk() {
        return kind == Kind.OK;
    }

    public String getTextContent() {
        return textContent;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public boolean isHttpError() {
        return kind == Kind.HTTP_ERROR;
    }

    public boolean isJsonRpcError() {
        return kind == Kind.JSON_RPC_ERROR;
    }

    public boolean isToolIsError() {
        return kind == Kind.TOOL_ERROR;
    }

    /**
     * 对端 session 失效信号：门面应丢弃缓存客户端并重握手一次。
     * 可能来自 {@code McpTransportSessionNotFoundException}，或 JSON-RPC 文案里的 session 失效语义。
     */
    public boolean isSessionMiss() {
        return sessionMiss;
    }
}
