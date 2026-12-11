package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 同时提供 Streamable HTTP（{@code /mcp}）和旧 SSE（{@code /sse} + {@code /message}）的本地桩。
 * SSE 的 JSON-RPC 结果只写在 {@code event: message} 上，POST 回 202 空体——官方 SSE 传输按这个线格式读。
 */
final class SdkBackedMcpFixture implements AutoCloseable {

    static final int MODE_SUCCESS = 0;
    static final int MODE_TOOL_ERROR = 1;
    static final int MODE_HTTP_503 = 2;
    static final int MODE_JSON_RPC_ERROR = 3;
    static final int MODE_SESSION_404_THEN_OK = 4;
    static final int MODE_EMPTY_TOOLS = 5;
    static final int MODE_HTTP_401 = 6;

    private final HttpServer server;
    private final AtomicInteger mode = new AtomicInteger(MODE_SUCCESS);
    private final AtomicInteger initializeCount = new AtomicInteger();
    private final AtomicInteger toolsCallCount = new AtomicInteger();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<String> protocolHeaders = new CopyOnWriteArrayList<>();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();
    private final List<String> tenantHeaders = new CopyOnWriteArrayList<>();
    private final AtomicReference<OutputStream> sseOut = new AtomicReference<>();
    private final Object sseLock = new Object();

    private SdkBackedMcpFixture(HttpServer server) {
        this.server = server;
    }

    static SdkBackedMcpFixture start() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        SdkBackedMcpFixture fixture = new SdkBackedMcpFixture(server);
        server.createContext("/mcp", fixture::handleStreamable);
        server.createContext("/sse", fixture::handleSse);
        server.createContext("/silent-sse", fixture::handleSilentSse);
        server.createContext("/message", fixture::handleSseMessage);
        server.start();
        return fixture;
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void setMode(int mode) {
        this.mode.set(mode);
    }

    int initializeCount() {
        return initializeCount.get();
    }

    List<String> requests() {
        return new ArrayList<>(requests);
    }

    List<String> protocolHeaders() {
        return new ArrayList<>(protocolHeaders);
    }

    List<String> authorizations() {
        return new ArrayList<>(authorizations);
    }

    List<String> tenantHeaders() {
        return new ArrayList<>(tenantHeaders);
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handleStreamable(HttpExchange exchange) throws IOException {
        record(exchange);
        if (!"POST".equals(exchange.getRequestMethod())) {
            writeBytes(exchange, 405, "text/plain", new byte[0]);
            return;
        }
        byte[] raw = exchange.getRequestBody().readAllBytes();
        String body = new String(raw, StandardCharsets.UTF_8);
        if (isNotification(body)) {
            exchange.getResponseHeaders().add("Mcp-Session-Id", "sess-1");
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
            return;
        }
        int current = mode.get();
        if (current == MODE_HTTP_503 && body.contains("tools/call")) {
            writeBytes(exchange, 503, "text/plain", "busy".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (current == MODE_HTTP_401 && (body.contains("tools/list") || body.contains("tools/call"))) {
            writeBytes(exchange, 401, "text/plain", "denied".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (current == MODE_SESSION_404_THEN_OK && body.contains("tools/call") && toolsCallCount.get() == 0) {
            toolsCallCount.incrementAndGet();
            writeBytes(exchange, 404, "text/plain", "session gone".getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (body.contains("tools/call")) {
            toolsCallCount.incrementAndGet();
        }
        byte[] json = responseJson(body, current).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.getResponseHeaders().add("Mcp-Session-Id", "sess-1");
        exchange.sendResponseHeaders(200, json.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(json);
        }
    }

    private void handleSse(HttpExchange exchange) throws IOException {
        record(exchange);
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        OutputStream os = exchange.getResponseBody();
        sseOut.set(os);
        try {
            os.write("event: endpoint\ndata: /message\n\n".getBytes(StandardCharsets.UTF_8));
            os.flush();
            while (!Thread.currentThread().isInterrupted()) {
                Thread.sleep(200L);
                os.write(": ping\n\n".getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException ignored) {
            // 客户端关掉流
        } finally {
            sseOut.compareAndSet(os, null);
            try {
                os.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private void handleSilentSse(HttpExchange exchange) throws IOException {
        record(exchange);
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        OutputStream os = exchange.getResponseBody();
        try {
            Thread.sleep(30_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            try {
                os.close();
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private void handleSseMessage(HttpExchange exchange) throws IOException {
        record(exchange);
        byte[] raw = exchange.getRequestBody().readAllBytes();
        String body = new String(raw, StandardCharsets.UTF_8);
        if (!isNotification(body)) {
            String json = responseJson(body, mode.get());
            synchronized (sseLock) {
                OutputStream os = sseOut.get();
                if (os != null) {
                    os.write(("event: message\ndata: " + json + "\n\n").getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
            }
        }
        exchange.sendResponseHeaders(202, -1);
        exchange.close();
    }

    private void record(HttpExchange exchange) {
        String path = exchange.getRequestURI().getPath();
        requests.add(exchange.getRequestMethod() + " " + path);
        String protocol = header(exchange, "MCP-Protocol-Version");
        if (protocol != null) {
            protocolHeaders.add(path + " " + protocol);
        }
        String authorization = header(exchange, "Authorization");
        if (authorization != null) {
            authorizations.add(authorization);
        }
        String tenant = header(exchange, "X-Tenant");
        if (tenant != null) {
            tenantHeaders.add(tenant);
        }
    }

    private static String header(HttpExchange exchange, String name) {
        return exchange.getRequestHeaders().getFirst(name);
    }

    private String responseJson(String requestBody, int currentMode) {
        Map<String, Object> request = JsonUtils.parseJsonObject(requestBody);
        Object id = request.get("id");
        String method = request.get("method") == null ? "" : request.get("method").toString();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", id);
        if ("initialize".equals(method)) {
            initializeCount.incrementAndGet();
            String protocolVersion = "2025-03-26";
            Object params = request.get("params");
            if (params instanceof Map<?, ?> paramMap && paramMap.get("protocolVersion") != null) {
                protocolVersion = paramMap.get("protocolVersion").toString();
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("protocolVersion", protocolVersion);
            result.put("capabilities", Map.of("tools", Map.of("listChanged", false)));
            result.put("serverInfo", Map.of("name", "fixture", "version", "1"));
            response.put("result", result);
            return JsonUtils.toJson(response);
        }
        if ("tools/list".equals(method)) {
            List<Map<String, Object>> tools = new ArrayList<>();
            if (currentMode != MODE_EMPTY_TOOLS) {
                Map<String, Object> tool = new LinkedHashMap<>();
                tool.put("name", "execute_sql");
                tool.put("description", "run sql");
                tool.put("inputSchema", Map.of("type", "object"));
                tools.add(tool);
            }
            response.put("result", Map.of("tools", tools));
            return JsonUtils.toJson(response);
        }
        if ("tools/call".equals(method) && currentMode == MODE_JSON_RPC_ERROR) {
            response.put("error", Map.of("code", -32000, "message", "boom"));
            return JsonUtils.toJson(response);
        }
        boolean toolError = "tools/call".equals(method) && currentMode == MODE_TOOL_ERROR;
        String text = toolError
                ? "Vastbase execute failed: syntax error"
                : "{\"status\":\"success\",\"results\":[]}";
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "text");
        content.put("text", text);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", List.of(content));
        result.put("isError", toolError);
        response.put("result", result);
        return JsonUtils.toJson(response);
    }

    private static boolean isNotification(String body) {
        Map<String, Object> request = JsonUtils.parseJsonObject(body);
        if (request.isEmpty()) {
            return true;
        }
        Object method = request.get("method");
        if (method != null && method.toString().startsWith("notifications/")) {
            return true;
        }
        return !request.containsKey("id");
    }

    private static void writeBytes(HttpExchange exchange, int status, String contentType, byte[] body)
            throws IOException {
        if (contentType != null) {
            exchange.getResponseHeaders().add("Content-Type", contentType);
        }
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }
}
