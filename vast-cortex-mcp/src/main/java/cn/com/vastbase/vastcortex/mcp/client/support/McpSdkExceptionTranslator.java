package cn.com.vastbase.vastcortex.mcp.client.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.http.ProbeHttp;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.mcp.client.McpToolCallResult;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema.JSONRPCResponse.JSONRPCError;
import io.modelcontextprotocol.spec.McpTransportException;
import io.modelcontextprotocol.spec.McpTransportSessionNotFoundException;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 官方 MCP SDK 异常 → 本仓 {@link McpToolCallResult.Kind} / {@link ProbeStatus}。
 * <p>
 * 对照表（单测 {@code McpSdkExceptionTranslatorTest} 钉住，改语义必须一起改测试）：
 * <pre>
 * SDK / 原因                                      tools/call Kind      探活 ProbeStatus
 * McpError（含被 "Client failed to initialize" 包住） JSON_RPC_ERROR     UNVERIFIED
 *   文案含 session+invalid/expired/not found/unknown  同上 + sessionMiss  UNVERIFIED
 * McpTransportException 且消息含 JSON-RPC / deserializ  JSON_RPC_ERROR     UNVERIFIED
 * VastCortexBadRequestException / 其它配置类 IAE       JSON_RPC_ERROR     UNVERIFIED
 * IllegalArgumentException 消息为 invalid endpoint url  TRANSPORT_ERROR    UNVERIFIED
 * McpTransportSessionNotFoundException             HTTP_ERROR(+sessionMiss)
 *   保留 observed / 消息中的状态码；都没有时默认 404     UNREACHABLE
 * 消息 "HTTP code:" / "Status code:" 或调用方观察到的状态码
 *   401 / 403                                      HTTP_ERROR           AUTH_FAILED
 *   其它 &gt;= 400                                    HTTP_ERROR           UNREACHABLE
 * HttpTimeoutException / TimeoutException / 中断    TRANSPORT_ERROR      UNREACHABLE
 *   文案固定 timeout / interrupted
 * IOException                                      TRANSPORT_ERROR      UNREACHABLE
 * 其它（含 Streamable 非 400/404 且消息无状态码、观察值也没有） TRANSPORT_ERROR  UNREACHABLE
 * </pre>
 * Streamable HTTP 在 SDK 0.17.2 里对非 400/404 的失败只抛
 * {@code RuntimeException("Failed to send message: ...")}，状态码不在消息里。
 * 调用方用 {@code observedHttpStatus} 把 JDK 客户端看到的状态补上；没有观察值时退回 TRANSPORT_ERROR。
 * 405 由传输层自己消化（表示服务端没有旁路 SSE），不要传进来。
 */
public final class McpSdkExceptionTranslator {

    static final String MESSAGE_TIMEOUT = "timeout";
    static final String MESSAGE_INTERRUPTED = "interrupted";
    public static final String MESSAGE_INVALID_URL = "invalid endpoint url";
    static final String JSON_RPC_PREFIX = "json-rpc error: ";
    static final String HTTP_PREFIX = "HTTP ";

    /** session 失效且看不到真实 HTTP 状态时的缺省码；与门面 {@code isSessionMiss} 共用此语义。 */
    public static final int SESSION_NOT_FOUND_HTTP_STATUS = 404;

    private static final int MAX_CAUSE_DEPTH = 16;
    private static final String INIT_WRAPPER_PREFIX = "Client failed to initialize";

    private static final Pattern HTTP_STATUS_IN_MESSAGE = Pattern.compile(
            "(?:HTTP code:|Status code:)\\s*(\\d{3})", Pattern.CASE_INSENSITIVE);

    private McpSdkExceptionTranslator() {
    }

    public static McpToolCallResult toToolCallResult(Throwable error, int observedHttpStatus) {
        Classified classified = classify(error, observedHttpStatus);
        return classified.toolCallResult;
    }

    public static ProbeAttempt toProbeAttempt(Throwable error, int observedHttpStatus) {
        Classified classified = classify(error, observedHttpStatus);
        return classified.probeAttempt;
    }

    private static Classified classify(Throwable error, int observedHttpStatus) {
        Facts facts = new Facts();
        collect(error, facts, 0);
        int status = facts.statusFromMessage;
        if (status <= 0) {
            status = observedHttpStatus;
        }

        if (facts.interrupted) {
            return of(McpToolCallResult.transportFailure(MESSAGE_INTERRUPTED),
                    ProbeStatus.UNREACHABLE, MESSAGE_INTERRUPTED);
        }
        if (facts.timeout) {
            return of(McpToolCallResult.transportFailure(MESSAGE_TIMEOUT),
                    ProbeStatus.UNREACHABLE, MESSAGE_TIMEOUT);
        }
        if (facts.sessionNotFound) {
            int sessionStatus = status >= 400 ? status : SESSION_NOT_FOUND_HTTP_STATUS;
            String message = HTTP_PREFIX + sessionStatus;
            ProbeStatus probeStatus = HttpUtils.isUnauthorized(sessionStatus)
                    ? ProbeStatus.AUTH_FAILED
                    : ProbeStatus.UNREACHABLE;
            return of(McpToolCallResult.httpFailure(sessionStatus, message, true), probeStatus, message);
        }
        if (facts.jsonRpc && isSessionInvalidMessage(facts.jsonRpcMessage)) {
            String message = jsonRpcMessage(facts.jsonRpcMessage);
            return of(McpToolCallResult.jsonRpcFailure(message, true), ProbeStatus.UNVERIFIED, message);
        }
        if (facts.jsonRpc) {
            String message = jsonRpcMessage(facts.jsonRpcMessage);
            return of(McpToolCallResult.jsonRpcFailure(message), ProbeStatus.UNVERIFIED, message);
        }
        if (facts.rejectedConfig) {
            String message = blankTo(facts.rejectedMessage, "invalid mcp client configuration");
            return of(McpToolCallResult.jsonRpcFailure(message), ProbeStatus.UNVERIFIED, message);
        }
        if (facts.invalidUrl) {
            return of(McpToolCallResult.transportFailure(MESSAGE_INVALID_URL),
                    ProbeStatus.UNVERIFIED, MESSAGE_INVALID_URL);
        }
        if (status >= 400) {
            String message = HTTP_PREFIX + status;
            ProbeStatus probeStatus = HttpUtils.isUnauthorized(status)
                    ? ProbeStatus.AUTH_FAILED
                    : ProbeStatus.UNREACHABLE;
            return of(McpToolCallResult.httpFailure(status, message), probeStatus, message);
        }
        if (facts.jsonRpcParse) {
            String message = jsonRpcMessage(facts.jsonRpcParseMessage);
            return of(McpToolCallResult.jsonRpcFailure(message), ProbeStatus.UNVERIFIED, message);
        }
        if (facts.io) {
            String message = blankTo(facts.ioMessage, "io failure");
            return of(McpToolCallResult.transportFailure(message), ProbeStatus.UNREACHABLE, message);
        }
        String message = blankTo(facts.genericMessage, "mcp transport error");
        return of(McpToolCallResult.transportFailure(message), ProbeStatus.UNREACHABLE, message);
    }

    private static Classified of(McpToolCallResult toolCallResult, ProbeStatus probeStatus, String probeMessage) {
        return new Classified(toolCallResult, ProbeAttempt.failure(probeStatus, probeMessage));
    }

    private static void collect(Throwable error, Facts facts, int depth) {
        if (error == null || depth > MAX_CAUSE_DEPTH) {
            return;
        }
        String typeName = error.getClass().getSimpleName();
        String message = error.getMessage();

        if (error instanceof McpError mcpError) {
            facts.jsonRpc = true;
            if (facts.jsonRpcMessage == null) {
                facts.jsonRpcMessage = formatMcpError(mcpError);
            }
        }
        if (error instanceof McpTransportSessionNotFoundException) {
            facts.sessionNotFound = true;
        }
        if (error instanceof McpTransportException && isJsonRpcParseMessage(message)) {
            facts.jsonRpcParse = true;
            if (facts.jsonRpcParseMessage == null) {
                facts.jsonRpcParseMessage = message;
            }
        }
        if (error instanceof VastCortexBadRequestException) {
            facts.rejectedConfig = true;
            if (facts.rejectedMessage == null) {
                facts.rejectedMessage = message;
            }
        }
        if (error instanceof IllegalArgumentException) {
            if (isInvalidUrlMessage(message)) {
                facts.invalidUrl = true;
            } else {
                facts.rejectedConfig = true;
                if (facts.rejectedMessage == null) {
                    facts.rejectedMessage = blankTo(message, "invalid mcp client configuration");
                }
            }
        }
        if (error instanceof HttpTimeoutException || error instanceof TimeoutException
                || typeName.contains("TimeoutException")) {
            facts.timeout = true;
        } else if (error instanceof IOException) {
            facts.io = true;
            if (facts.ioMessage == null) {
                facts.ioMessage = ProbeHttp.safeIoMessage((IOException) error);
            }
        }
        if (error instanceof InterruptedException) {
            facts.interrupted = true;
        }
        int parsed = parseHttpStatus(message);
        if (parsed >= 400 && facts.statusFromMessage <= 0) {
            facts.statusFromMessage = parsed;
        }
        if (facts.genericMessage == null && message != null && !message.isBlank()
                && !message.startsWith(INIT_WRAPPER_PREFIX)) {
            facts.genericMessage = message;
        }

        Throwable cause = error.getCause();
        if (cause != null && cause != error) {
            collect(cause, facts, depth + 1);
        }
    }

    private static String formatMcpError(McpError error) {
        JSONRPCError rpc = error.getJsonRpcError();
        if (rpc == null) {
            return error.getMessage();
        }
        String detail = rpc.message();
        if (detail == null || detail.isBlank()) {
            return "code=" + rpc.code();
        }
        return "code=" + rpc.code() + " " + detail;
    }

    private static boolean isSessionInvalidMessage(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (!lower.contains("session")) {
            return false;
        }
        if (lower.contains("invalid")) {
            return true;
        }
        if (lower.contains("expired")) {
            return true;
        }
        if (lower.contains("not found")) {
            return true;
        }
        return lower.contains("unknown");
    }

    private static boolean isJsonRpcParseMessage(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("json-rpc")) {
            return true;
        }
        return lower.contains("deserializ");
    }

    private static boolean isInvalidUrlMessage(String message) {
        if (message == null) {
            return false;
        }
        return MESSAGE_INVALID_URL.equals(message.trim());
    }

    private static int parseHttpStatus(String message) {
        if (message == null || message.isBlank()) {
            return 0;
        }
        Matcher matcher = HTTP_STATUS_IN_MESSAGE.matcher(message);
        if (!matcher.find()) {
            return 0;
        }
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String jsonRpcMessage(String detail) {
        if (detail == null || detail.isBlank()) {
            return JSON_RPC_PREFIX.trim();
        }
        if (detail.startsWith(JSON_RPC_PREFIX)) {
            return detail;
        }
        return JSON_RPC_PREFIX + detail;
    }

    private static String blankTo(String value, String fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        return value;
    }

    private static final class Facts {
        private boolean jsonRpc;
        private boolean jsonRpcParse;
        private boolean sessionNotFound;
        private boolean timeout;
        private boolean interrupted;
        private boolean io;
        private boolean invalidUrl;
        private boolean rejectedConfig;
        private int statusFromMessage;
        private String jsonRpcMessage;
        private String jsonRpcParseMessage;
        private String rejectedMessage;
        private String ioMessage;
        private String genericMessage;
    }

    private static final class Classified {
        private final McpToolCallResult toolCallResult;
        private final ProbeAttempt probeAttempt;

        private Classified(McpToolCallResult toolCallResult, ProbeAttempt probeAttempt) {
            this.toolCallResult = toolCallResult;
            this.probeAttempt = probeAttempt;
        }
    }
}
