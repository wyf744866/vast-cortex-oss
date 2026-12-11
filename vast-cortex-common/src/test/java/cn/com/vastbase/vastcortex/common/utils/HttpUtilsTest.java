package cn.com.vastbase.vastcortex.common.utils;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpUtilsTest {

    private HttpServer server;
    private String baseUrl;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ping", exchange -> {
            byte[] body = "pong".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("X-Trace", "t-1");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        server.createContext("/echo", exchange -> {
            byte[] req = exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, req.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(req);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void getReturnsStatusBodyAndHeader() throws Exception {
        HttpUtils.HttpResult result = HttpUtils.get(baseUrl + "/ping");
        assertThat(result.getStatusCode()).isEqualTo(200);
        assertThat(result.getBody()).isEqualTo("pong");
        assertThat(result.header("X-Trace")).isEqualTo("t-1");
        assertThat(result.is2xx()).isTrue();
    }

    @Test
    void postJsonSendsBody() throws Exception {
        AtomicReference<String> seenAuth = new AtomicReference<>();
        server.createContext("/secure", exchange -> {
            seenAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        HttpUtils.HttpResult result = HttpUtils.postJson(
                baseUrl + "/secure",
                "{\"a\":1}",
                Map.of("Authorization", "Bearer tok"),
                Duration.ofSeconds(3));
        assertThat(result.getStatusCode()).isEqualTo(200);
        assertThat(result.getBody()).contains("ok");
        assertThat(seenAuth.get()).isEqualTo("Bearer tok");
    }

    @Test
    void trimTrailingSlashAndJoinUrl() {
        assertThat(HttpUtils.trimTrailingSlash("https://ex.com/v1/")).isEqualTo("https://ex.com/v1");
        assertThat(HttpUtils.joinUrl("https://ex.com/v1/", "/datasets?page=1"))
                .isEqualTo("https://ex.com/v1/datasets?page=1");
        assertThat(HttpUtils.joinUrl("https://ex.com/v1", "datasets"))
                .isEqualTo("https://ex.com/v1/datasets");
    }

    @Test
    void statusHelpers() {
        assertThat(HttpUtils.is2xx(200)).isTrue();
        assertThat(HttpUtils.isUnauthorized(401)).isTrue();
        assertThat(HttpUtils.isUnauthorized(500)).isFalse();
    }

    @Test
    void exceptionMessageFallsBackToClassName() {
        assertThat(HttpUtils.exceptionMessage(new IOException())).isEqualTo("IOException");
        assertThat(HttpUtils.exceptionMessage(new IOException("boom"))).isEqualTo("boom");
    }
}
