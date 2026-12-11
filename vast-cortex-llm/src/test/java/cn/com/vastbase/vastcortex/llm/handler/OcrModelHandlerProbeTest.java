package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class OcrModelHandlerProbeTest {

    private HttpServer server;
    private String upstreamBase;
    private OcrModelHandler handler;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        upstreamBase = "http://127.0.0.1:" + server.getAddress().getPort();
        handler = new OcrModelHandler();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void openaiProbeSucceedsOnChatCompletion() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("openai-ocr", OcrStyle.OPENAI, upstreamBase);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isTrue();
    }

    @Test
    void multipartProbeSucceedsOnEnvelope() {
        server.createContext("/invoke", exchange -> {
            byte[] body = "{\"status\":200,\"message\":\"ok\",\"data\":{\"file_type\":\"image\",\"pre\":[\"a\",\"b\"]}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("mp-ocr", OcrStyle.MULTIPART, upstreamBase + "/invoke");
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isTrue();
    }

    @Test
    void openaiProbeFailsOnEmptyChoices() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("openai-ocr", OcrStyle.OPENAI, upstreamBase);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
    }

    @Test
    void openaiProbeSucceedsWhenContentBlank() {
        // 1×1 透明图 OCR 常返回空 content；有 message 即视为连通
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("openai-ocr", OcrStyle.OPENAI, upstreamBase);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isTrue();
    }

    @Test
    void multipartProbeSucceedsWhenPreEmpty() {
        // 与 openai 探针一致：1×1 透明图常回空 pre；信封合法即视为连通
        server.createContext("/invoke", exchange -> {
            byte[] body = "{\"status\":200,\"message\":\"ok\",\"data\":{\"file_type\":\"image\",\"pre\":[]}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("mp-ocr", OcrStyle.MULTIPART, upstreamBase + "/invoke");
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isTrue();
    }

    @Test
    void multipartProbeReportsBusinessFailureWithUpstreamStatus() {
        server.createContext("/invoke", exchange -> {
            byte[] body = "{\"status\":400,\"message\":\"image format not supported\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        ModelConfig cfg = ocr("mp-ocr", OcrStyle.MULTIPART, upstreamBase + "/invoke");
        ProbeAttempt attempt = handler.probeConnectivity(cfg);
        assertThat(attempt.isSuccess()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
        assertThat(attempt.getMessage()).contains("status=400").contains("image format not supported");
    }

    private static ModelConfig ocr(String model, OcrStyle style, String baseUrl) {
        ModelConfig cfg = new ModelConfig("id", "ocr", ModelType.OCR, baseUrl, "sk", model, null, null);
        cfg.setOcrStyle(style);
        return cfg;
    }
}
