package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.mcp.client.exception.McpClientException;
import cn.com.vastbase.vastcortex.mcp.client.support.McpSdkExceptionTranslator;
import cn.com.vastbase.vastcortex.mcp.client.support.StatusCapturingHttpClient;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.spec.McpClientTransport;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本进程 MCP 门面：探活 {@code tools/list} 与内部 {@code tools/call} 都走官方
 * {@code io.modelcontextprotocol.sdk} 的同步客户端，不再自研 JSON-RPC。
 * <p>
 * 生命周期（两条路径不共用连接）：
 * <ul>
 * <li>探活 {@link #listTools} 每次新建 client、{@code initialize}、调用后立刻关闭，避免脏 session。</li>
 * <li>{@link #callTool} 仅在登记有 id 时按 id 缓存<strong>已经 initialize</strong> 的 client。
 * 指纹（protocol + url + apiKey + headers + timeout）变化，或对端报 session 失效时，关掉旧 client 再新建。
 * 没有 id 的临时 endpoint 不缓存，用完即关。</li>
 * </ul>
 * 登记 {@code http} 固定 Streamable HTTP，{@code sse} 固定 SSE，不会自动改选。
 * 探活读超时用 {@link ProbeTimeouts#PROBE_READ_TIMEOUT}，与登记 timeout 解耦；
 * {@code tools/call} 的请求超时用登记 timeout（缺省 {@link McpDefaults#DEFAULT_TIMEOUT_SECONDS}）。
 */
@Component
public class McpClient implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(McpClient.class);

    /** 探活请求 / 握手超时，对齐探活预算，不跟登记 timeout 走。 */
    private static final Duration PROBE_REQUEST_TIMEOUT = ProbeTimeouts.PROBE_READ_TIMEOUT;
    /** 关停时等待在途调用结束的上限。 */
    private static final long CLOSE_WAIT_MILLIS = 30_000L;

    private final Object cacheLock = new Object();
    private final Map<String, OpenedClient> callClients = new LinkedHashMap<>();

    /**
     * 探活入口：每次新建并关闭官方 client，不碰 {@link #callTool} 的缓存。
     * 失败抛 {@link McpClientException}（里面已经是探活状态），不抛受检异常。
     */
    public Object listTools(RemoteMcpEndpoint endpoint) {
        if (endpoint == null || endpoint.getEndpoint() == null || endpoint.getEndpoint().isBlank()) {
            throw new VastCortexBadRequestException("endpoint is blank");
        }
        OpenedClient opened = open(endpoint, PROBE_REQUEST_TIMEOUT);
        try {
            return invokeListTools(opened);
        } finally {
            closeQuietly(opened);
        }
    }

    private Object invokeListTools(OpenedClient opened) {
        if (!opened.enter()) {
            throw mapped(new IllegalStateException("mcp client closed"), 0);
        }
        long ticket = opened.capture.begin();
        try {
            McpSchema.ListToolsResult listed = opened.client.listTools();
            opened.capture.consume(ticket);
            return toToolsMap(listed);
        } catch (McpClientException e) {
            throw e;
        } catch (RuntimeException e) {
            throw mapped(e, opened.capture.consume(ticket));
        } finally {
            opened.leave();
        }
    }

    /**
     * 握手后调用 {@code tools/call}。HTTP / JSON-RPC / 工具 isError / 传输失败都收成
     * {@link McpToolCallResult}，不往外抛业务失败。
     */
    public McpToolCallResult callTool(RemoteMcpEndpoint endpoint,
                                      String toolName,
                                      Map<String, Object> arguments) {
        if (endpoint == null || endpoint.getEndpoint() == null || endpoint.getEndpoint().isBlank()) {
            return McpToolCallResult.transportFailure("endpoint is blank");
        }
        if (toolName == null || toolName.isBlank()) {
            return McpToolCallResult.transportFailure("tool name is blank");
        }
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        try {
            return callWithLifecycle(endpoint, toolName, args);
        } catch (McpClientException e) {
            return e.getToolCallResult();
        } catch (RuntimeException e) {
            noteInterrupt(e);
            return McpSdkExceptionTranslator.toToolCallResult(e, 0);
        }
    }

    /**
     * 丢掉指定登记 id 的缓存 client（delete / disable / 配置变更后调用）。
     */
    public void invalidate(String endpointId) {
        if (endpointId == null || endpointId.isBlank()) {
            return;
        }
        OpenedClient removed;
        synchronized (cacheLock) {
            removed = callClients.remove(endpointId.trim());
        }
        closeQuietly(removed);
    }

    @Override
    public void destroy() {
        List<OpenedClient> opened;
        synchronized (cacheLock) {
            opened = new ArrayList<>(callClients.values());
            callClients.clear();
        }
        for (OpenedClient client : opened) {
            closeQuietly(client);
        }
    }

    private McpToolCallResult callWithLifecycle(RemoteMcpEndpoint endpoint,
                                                String toolName,
                                                Map<String, Object> args) {
        String cacheKey = cacheKey(endpoint);
        if (cacheKey == null) {
            OpenedClient opened = open(endpoint, callTimeout(endpoint));
            try {
                return invoke(opened, toolName, args);
            } finally {
                closeQuietly(opened);
            }
        }
        OpenedClient opened = borrow(cacheKey, endpoint);
        try {
            return invoke(opened, toolName, args);
        } catch (McpClientException first) {
            if (!isSessionMiss(first.getToolCallResult())) {
                throw first;
            }
            evict(cacheKey, opened);
            OpenedClient rebuilt = borrow(cacheKey, endpoint);
            return invoke(rebuilt, toolName, args);
        }
    }

    private McpToolCallResult invoke(OpenedClient opened, String toolName, Map<String, Object> args) {
        if (!opened.enter()) {
            throw mapped(new IllegalStateException("mcp client closed"), 0);
        }
        long ticket = opened.capture.begin();
        try {
            McpSchema.CallToolResult result = opened.client.callTool(
                    new McpSchema.CallToolRequest(toolName, args));
            opened.capture.consume(ticket);
            return toToolResult(result);
        } catch (RuntimeException e) {
            throw mapped(e, opened.capture.consume(ticket));
        } finally {
            opened.leave();
        }
    }

    private OpenedClient borrow(String cacheKey, RemoteMcpEndpoint endpoint) {
        String fingerprint = fingerprint(endpoint);
        synchronized (cacheLock) {
            OpenedClient existing = callClients.get(cacheKey);
            if (existing != null && fingerprint.equals(existing.fingerprint) && !existing.closing) {
                return existing;
            }
        }
        OpenedClient created = open(endpoint, callTimeout(endpoint));
        created.fingerprint = fingerprint;
        OpenedClient stale;
        synchronized (cacheLock) {
            OpenedClient existing = callClients.get(cacheKey);
            if (existing != null && fingerprint.equals(existing.fingerprint) && !existing.closing) {
                closeAbandoned(created);
                return existing;
            }
            stale = existing;
            callClients.put(cacheKey, created);
        }
        closeQuietly(stale);
        return created;
    }

    private void evict(String cacheKey, OpenedClient opened) {
        synchronized (cacheLock) {
            OpenedClient current = callClients.get(cacheKey);
            if (current == opened) {
                callClients.remove(cacheKey);
            }
        }
        closeQuietly(opened);
    }

    private OpenedClient open(RemoteMcpEndpoint endpoint, Duration requestTimeout) {
        StatusCapturingHttpClient.HttpStatusCapture capture = new StatusCapturingHttpClient.HttpStatusCapture();
        McpSyncClient sync = null;
        long ticket = capture.begin();
        try {
            sync = buildAndInitialize(endpoint, requestTimeout, capture);
            capture.consume(ticket);
            OpenedClient opened = new OpenedClient();
            opened.client = sync;
            opened.capture = capture;
            opened.fingerprint = fingerprint(endpoint);
            return opened;
        } catch (RuntimeException e) {
            closeSync(sync);
            throw mapped(e, capture.consume(ticket));
        }
    }

    private McpSyncClient buildAndInitialize(RemoteMcpEndpoint endpoint,
                                             Duration requestTimeout,
                                             StatusCapturingHttpClient.HttpStatusCapture capture) {
        McpConnectionPlan plan = McpTransportFactory.plan(endpoint, requestTimeout);
        McpSyncHttpClientRequestCustomizer customizer = (builder, method, uri, body, context) ->
                applyPlanHeaders(builder, plan);
        HttpClient.Builder httpBuilder = new StatusCapturingHttpClient.Builder(
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .followRedirects(HttpClient.Redirect.NORMAL),
                capture);
        McpClientTransport transport = plan.createTransport(httpBuilder, customizer);
        McpSyncClient sync = io.modelcontextprotocol.client.McpClient.sync(transport)
                .clientInfo(McpSchema.Implementation.builder(
                        McpTransportFactory.CLIENT_NAME, McpTransportFactory.CLIENT_VERSION).build())
                .requestTimeout(requestTimeout)
                .initializationTimeout(requestTimeout)
                .build();
        sync.initialize();
        return sync;
    }

    private static Map<String, Object> toToolsMap(McpSchema.ListToolsResult listed) {
        if (listed == null || listed.tools() == null) {
            throw new McpClientException(
                    McpToolCallResult.jsonRpcFailure("tools/list missing tools"),
                    McpSdkExceptionTranslator.toProbeAttempt(
                            new VastCortexBadRequestException("tools/list missing tools"), 0));
        }
        List<Map<String, Object>> tools = new ArrayList<>();
        for (McpSchema.Tool tool : listed.tools()) {
            if (tool == null || tool.name() == null || tool.name().isBlank()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", tool.name());
            if (tool.description() != null) {
                item.put("description", tool.description());
            }
            tools.add(item);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tools", tools);
        return result;
    }

    private static McpToolCallResult toToolResult(McpSchema.CallToolResult result) {
        if (result == null) {
            return McpToolCallResult.jsonRpcFailure("tools/call missing result");
        }
        String text = extractText(result.content());
        if (Boolean.TRUE.equals(result.isError())) {
            if (text == null) {
                return McpToolCallResult.toolError("tool reported isError");
            }
            return McpToolCallResult.toolError(text);
        }
        if (text == null) {
            return McpToolCallResult.success("");
        }
        return McpToolCallResult.success(text);
    }

    private static String extractText(List<McpSchema.Content> content) {
        if (content == null || content.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (McpSchema.Content entry : content) {
            if (!(entry instanceof McpSchema.TextContent textContent)) {
                continue;
            }
            if (textContent.text() == null) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append('\n');
            }
            sb.append(textContent.text());
        }
        if (sb.isEmpty()) {
            return null;
        }
        return sb.toString();
    }

    private static void applyPlanHeaders(java.net.http.HttpRequest.Builder builder, McpConnectionPlan plan) {
        for (Map.Entry<String, String> entry : plan.headers().entrySet()) {
            if (entry.getKey() == null || entry.getKey().isBlank() || entry.getValue() == null) {
                continue;
            }
            try {
                builder.setHeader(entry.getKey(), entry.getValue());
            } catch (IllegalArgumentException e) {
                throw new VastCortexBadRequestException("invalid mcp header: " + entry.getKey());
            }
        }
    }

    private static Duration callTimeout(RemoteMcpEndpoint endpoint) {
        int seconds = McpDefaults.timeoutOrDefault(endpoint.getTimeout());
        return Duration.ofSeconds(seconds);
    }

    static String cacheKey(RemoteMcpEndpoint endpoint) {
        if (endpoint == null || endpoint.getId() == null || endpoint.getId().isBlank()) {
            return null;
        }
        return endpoint.getId().trim();
    }

    static String fingerprint(RemoteMcpEndpoint endpoint) {
        return McpDefaults.protocolOrDefault(endpoint.getProtocol())
                + '\0' + nullToEmpty(endpoint.getEndpoint()).trim()
                + '\0' + nullToEmpty(endpoint.getApiKey())
                + '\0' + nullToEmpty(endpoint.getHeaders())
                + '\0' + McpDefaults.timeoutOrDefault(endpoint.getTimeout());
    }

    /**
     * session 自愈：translator 打上的类型/文案信号，或观察/消息还原出的 HTTP 404
     * （Streamable 对 session gone 有时只给状态码、不抛 SessionNotFoundException）。
     */
    private static boolean isSessionMiss(McpToolCallResult result) {
        if (result == null) {
            return false;
        }
        if (result.isSessionMiss()) {
            return true;
        }
        return result.isHttpError()
                && result.getHttpStatus() == McpSdkExceptionTranslator.SESSION_NOT_FOUND_HTTP_STATUS;
    }

    private static McpClientException mapped(Throwable error, int observedHttpStatus) {
        noteInterrupt(error);
        return new McpClientException(
                McpSdkExceptionTranslator.toToolCallResult(error, observedHttpStatus),
                McpSdkExceptionTranslator.toProbeAttempt(error, observedHttpStatus));
    }

    private static void noteInterrupt(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 16) {
            if (current instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                return;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                return;
            }
            current = cause;
            depth++;
        }
    }

    private static void closeAbandoned(OpenedClient opened) {
        if (opened == null) {
            return;
        }
        closeSync(opened.client);
    }

    private static void closeQuietly(OpenedClient opened) {
        if (opened == null) {
            return;
        }
        opened.beginClose();
        opened.awaitIdle(CLOSE_WAIT_MILLIS);
        closeSync(opened.client);
    }

    private static void closeSync(McpSyncClient client) {
        if (client == null) {
            return;
        }
        try {
            client.close();
        } catch (RuntimeException e) {
            log.debug("mcp client close failed: {}", e.toString());
        }
    }

    private static String nullToEmpty(String value) {
        if (value == null) {
            return "";
        }
        return value;
    }

    private static final class OpenedClient {
        private final Object gate = new Object();
        private int inflight;
        private boolean closing;
        private McpSyncClient client;
        private StatusCapturingHttpClient.HttpStatusCapture capture;
        private String fingerprint;

        private boolean enter() {
            synchronized (gate) {
                if (closing) {
                    return false;
                }
                inflight++;
                return true;
            }
        }

        private void leave() {
            synchronized (gate) {
                inflight--;
                if (closing && inflight == 0) {
                    gate.notifyAll();
                }
            }
        }

        private void beginClose() {
            synchronized (gate) {
                closing = true;
                if (inflight == 0) {
                    gate.notifyAll();
                }
            }
        }

        private void awaitIdle(long waitMillis) {
            long deadline = System.currentTimeMillis() + waitMillis;
            synchronized (gate) {
                closing = true;
                while (inflight > 0) {
                    long remaining = deadline - System.currentTimeMillis();
                    if (remaining <= 0) {
                        log.warn("mcp client close waited {}ms with {} in-flight calls",
                                waitMillis, inflight);
                        return;
                    }
                    try {
                        gate.wait(remaining);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        }
    }

}
