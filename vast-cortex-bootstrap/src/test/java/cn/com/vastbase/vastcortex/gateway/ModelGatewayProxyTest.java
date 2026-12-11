package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayFailoverCooldown;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ModelGatewayProxyTest {

    private static final byte[] SSE_OK = ("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n"
            + "data: {\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1,\"total_tokens\":2}}\n"
            + "data: [DONE]\n").getBytes(StandardCharsets.UTF_8);

    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        // 默认单线程 executor 会把多个 handler 串行化（如停滞用例），换成线程池
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void failoversFrom429ToNextModel() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                writeStatus(exchange, 429, "{\"error\":\"busy\"}");
                return;
            }
            writeStatus(exchange, 200, "{\"ok\":true}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get();

        assertEquals(200, response.getStatusCode().value());
        assertEquals(2, hits.get());
    }

    @Test
    void doesNotFailoverOn400() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                writeStatus(exchange, 400, "bad");
                return;
            }
            writeStatus(exchange, 200, "{\"ok\":true}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get();

        assertEquals(400, response.getStatusCode().value());
        assertEquals(1, hits.get());
        assertEquals("bad", readUtf8((byte[]) response.getBody()));
    }

    @Test
    void singleNode429PassesThroughUpstreamNot503() throws Exception {
        serveCompletions(exchange -> {
            exchange.getResponseHeaders().add("Retry-After", "12");
            writeStatus(exchange, 429, "{\"error\":\"busy\"}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get();

        assertEquals(429, response.getStatusCode().value());
        assertEquals("12", response.getHeaders().getFirst("Retry-After"));
        assertEquals("{\"error\":\"busy\"}", readUtf8((byte[]) response.getBody()));
    }

    @Test
    void exhaustedChainPassesThroughLastUpstream429AndRetryAfter() throws Exception {
        serveCompletions(exchange -> {
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"second\"")) {
                exchange.getResponseHeaders().add("Retry-After", "8");
                writeStatus(exchange, 429, "{\"error\":\"b\"}");
                return;
            }
            exchange.getResponseHeaders().add("Retry-After", "3");
            writeStatus(exchange, 429, "{\"error\":\"a\"}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get();

        assertEquals(429, response.getStatusCode().value());
        assertEquals("8", response.getHeaders().getFirst("Retry-After"));
        assertEquals("{\"error\":\"b\"}", readUtf8((byte[]) response.getBody()));
    }

    @Test
    void failoversFrom503ToNextModel() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                writeStatus(exchange, 503, "down");
                return;
            }
            writeStatus(exchange, 200,
                    "{\"ok\":true,\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":1,\"total_tokens\":2}}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get();

        assertEquals(200, response.getStatusCode().value());
        assertEquals(2, hits.get());
    }

    @Test
    void skipsCoolingPrimaryOnNextRequest() throws Exception {
        AtomicInteger firstHits = new AtomicInteger();
        AtomicInteger secondHits = new AtomicInteger();
        serveCompletions(exchange -> {
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                firstHits.incrementAndGet();
                writeStatus(exchange, 429, "busy");
                return;
            }
            secondHits.incrementAndGet();
            writeStatus(exchange, 200, "{\"ok\":true}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> first = ((ResponseEntity<?>) proxy.proxy(requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get());
        assertEquals(200, first.getStatusCode().value());
        assertEquals(1, firstHits.get());
        assertEquals(1, secondHits.get());

        ResponseEntity<?> second = ((ResponseEntity<?>) proxy.proxy(requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get());
        assertEquals(200, second.getStatusCode().value());
        assertEquals(1, firstHits.get());
        assertEquals(2, secondHits.get());
    }

    @Test
    void triesOriginalOrderWhenAllNodesCooling() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            writeStatus(exchange, 429, "busy");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> first = ((ResponseEntity<?>) proxy.proxy(requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get());
        assertEquals(429, first.getStatusCode().value());
        assertEquals(2, hits.get());

        ResponseEntity<?> second = ((ResponseEntity<?>) proxy.proxy(requestBody("{\"model\":\"default\"}"), new MockHttpServletResponse()).get());
        assertEquals(429, second.getStatusCode().value());
        assertEquals(4, hits.get());
    }

    @Test
    void streamFailoversAtHeadersFrom503ToNext() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                writeStatus(exchange, 503, "down");
                return;
            }
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, SSE_OK.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(SSE_OK);
            }
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        Object body = proxy.proxy(requestBody("{\"model\":\"default\",\"stream\":true}"), servletResponse).get();
        assertEquals(200, servletResponse.getStatus());
        assertEquals("text/event-stream", servletResponse.getContentType());
        StreamingResponseBody streamBody = assertInstanceOf(StreamingResponseBody.class, body);
        assertEquals(2, hits.get());

        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        streamBody.writeTo(sink);
        String out = sink.toString(StandardCharsets.UTF_8);
        assertTrue(out.contains("[DONE]"));
    }

    @Test
    void streamFailoversOn429EvenWithMalformedContentType() throws Exception {
        AtomicInteger hits = new AtomicInteger();
        serveCompletions(exchange -> {
            hits.incrementAndGet();
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                byte[] payload = "{\"error\":\"busy\"}".getBytes(StandardCharsets.UTF_8);
                // 未闭合引号：MediaType.parseMediaType 会抛 InvalidMediaTypeException
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=\"utf-8");
                exchange.sendResponseHeaders(429, payload.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(payload);
                }
                return;
            }
            writeStatus(exchange, 200, "{\"ok\":true}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        proxy.proxy(requestBody("{\"model\":\"default\",\"stream\":true}"), servletResponse).get();

        assertEquals(200, servletResponse.getStatus());
        assertEquals(2, hits.get());
    }

    @Test
    void streamHeaderExhaustionPassesThroughLastStatusNot503() throws Exception {
        serveCompletions(exchange -> {
            exchange.getResponseHeaders().add("Retry-After", "5");
            writeStatus(exchange, 429, "{\"error\":\"busy\"}");
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")));
        ResponseEntity<?> response = (ResponseEntity<?>) proxy.proxy(
                requestBody("{\"model\":\"default\",\"stream\":true}"), new MockHttpServletResponse()).get();

        assertEquals(429, response.getStatusCode().value());
        assertEquals("5", response.getHeaders().getFirst("Retry-After"));
        assertFalse(response.getBody() instanceof StreamingResponseBody);
        assertEquals("{\"error\":\"busy\"}", readUtf8((byte[]) response.getBody()));
    }

    @Test
    void streamFailoverDoesNotHangWhenErrorBodyStalls() throws Exception {
        CountDownLatch stall = new CountDownLatch(1);
        serveCompletions(exchange -> {
            String body = readUtf8(exchange.getRequestBody().readAllBytes());
            if (body.contains("\"model\":\"first\"")) {
                // 发完 429 响应头与部分 body 后停滞：模拟故障上游不发完也不关流
                byte[] partial = "{\"error\":\"bu".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(429, 100);
                OutputStream os = exchange.getResponseBody();
                os.write(partial);
                os.flush();
                try {
                    stall.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    os.close();
                }
                return;
            }
            writeStatus(exchange, 200, "{\"ok\":true}");
        });

        LlmProperties props = testProps();
        props.setStreamFirstByteTimeout(Duration.ofMillis(300));
        ModelGatewayProxy proxy = newProxy(List.of(model("first"), model("second")), props);
        try {
            long start = System.nanoTime();
            Object body = proxy
                    .proxy(requestBody("{\"model\":\"default\",\"stream\":true}"), new MockHttpServletResponse())
                    .get(5, TimeUnit.SECONDS);

            assertInstanceOf(StreamingResponseBody.class, body);
            long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            assertTrue(elapsedMillis < 5000, "错误 body 读取应被截断并 failover，实际耗时 " + elapsedMillis + "ms");
        } finally {
            stall.countDown();
        }
    }

    @Test
    void streamCopiesBodyAndCompletes() throws Exception {
        serveCompletions(exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, SSE_OK.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(SSE_OK);
            }
        });

        ModelGatewayProxy proxy = newProxy(List.of(model("second")));
        // 单测不过 MVC 异步派发（当年 500 逃过单测的盲区）；这里锁死"裸 StreamingResponseBody + 头在 response"契约
        MockHttpServletResponse servletResponse = new MockHttpServletResponse();
        StreamingResponseBody streamBody = assertInstanceOf(StreamingResponseBody.class,
                proxy.proxy(requestBody("{\"model\":\"default\",\"stream\":true}"), servletResponse).get());
        assertEquals(200, servletResponse.getStatus());
        assertEquals("text/event-stream", servletResponse.getContentType());

        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        streamBody.writeTo(sink);
        String out = sink.toString(StandardCharsets.UTF_8);
        assertTrue(out.contains("[DONE]"));
        assertTrue(out.contains("prompt_tokens"));
    }

    private void serveCompletions(HttpHandler handler) {
        try {
            server.removeContext("/v1/chat/completions");
        } catch (IllegalArgumentException ignored) {
            // 首次注册
        }
        server.createContext("/v1/chat/completions", handler);
    }

    private ModelGatewayProxy newProxy(List<ModelConfig> chain) {
        return newProxy(chain, testProps());
    }

    private ModelGatewayProxy newProxy(List<ModelConfig> chain, LlmProperties props) {
        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.gatewayChain("default", null)).thenReturn(chain);
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("test-gateway-");
        return new ModelGatewayProxy(
                systemModels,
                new ObjectMapper(),
                props,
                new GatewayRateLimiter(),
                new GatewayFailoverCooldown(props),
                executor);
    }

    private static LlmProperties testProps() {
        LlmProperties props = new LlmProperties();
        props.setConnectTimeout(Duration.ofSeconds(2));
        props.setReadTimeout(Duration.ofSeconds(5));
        props.setStreamFirstByteTimeout(Duration.ofSeconds(5));
        props.setStreamIdleTimeout(Duration.ofSeconds(5));
        props.setGatewayAsyncPoolSize(4);
        props.setGatewayRateLimitPerMinute(0);
        return props;
    }

    private ModelConfig model(String upstreamName) {
        ModelConfig config = new ModelConfig();
        config.setId(upstreamName);
        config.setModel(upstreamName);
        config.setBaseUrl(baseUrl);
        config.setPathStyle(PathStyle.AUTO);
        config.setApiKey("sk-test");
        config.setEnabled(true);
        return config;
    }

    private static void writeStatus(com.sun.net.httpserver.HttpExchange exchange, int status, String body)
            throws IOException {
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, payload.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(payload);
        }
    }

    private static String readUtf8(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static HttpServletRequest requestBody(String json) throws IOException {
        HttpServletRequest request = mock(HttpServletRequest.class);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        when(request.getInputStream()).thenReturn(new ServletInputStream() {
            private final ByteArrayInputStream in = new ByteArrayInputStream(bytes);

            @Override
            public boolean isFinished() {
                return in.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(ReadListener readListener) {
            }

            @Override
            public int read() {
                return in.read();
            }
        });
        return request;
    }
}
