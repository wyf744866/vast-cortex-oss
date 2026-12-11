package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InferenceGatewayProxyTest {

    private HttpServer server;
    private String upstreamBase;
    private SystemModelService systemModelService;
    private InferenceGatewayProxy proxy;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        upstreamBase = "http://127.0.0.1:" + server.getAddress().getPort();
        systemModelService = mock(SystemModelService.class);
        LlmProperties props = new LlmProperties();
        props.setGatewayRateLimitPerMinute(0);
        proxy = new InferenceGatewayProxy(systemModelService, new GatewayRateLimiter(), props);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void embeddingsForwardsAbsoluteUrlAndRewritesModel() {
        AtomicReference<String> seenBody = new AtomicReference<>();
        AtomicReference<String> seenAuth = new AtomicReference<>();
        server.createContext("/v1/conmon-embeddings", exchange -> {
            seenAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            seenBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"data\":[{\"embedding\":[0.1],\"index\":0}],\"model\":\"upstream-emb\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig(
                "e1", "emb", ModelType.EMBEDDING,
                upstreamBase + "/v1/conmon-embeddings", "sk-up", "upstream-emb", null, null);
        cfg.setPathStyle(PathStyle.ABSOLUTE);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "proj-a"))
                .thenReturn(Optional.of(cfg));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent("{\"model\":\"embedding\",\"input\":[\"hi\"]}".getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = proxy.proxyEmbeddings(request);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(seenAuth.get()).isEqualTo("Bearer sk-up");
        assertThat(seenBody.get()).contains("\"model\":\"upstream-emb\"");
        assertThat(seenBody.get()).doesNotContain("\"model\":\"embedding\"");
    }

    @Test
    void missingAliasIs503() {
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "proj-a"))
                .thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent("{}".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> proxy.proxyEmbeddings(request))
                .isInstanceOf(VastCortexLLMUnavailableException.class);
    }

    @Test
    void arrayBodyIs400() {
        ModelConfig cfg = new ModelConfig(
                "e1", "emb", ModelType.EMBEDDING,
                upstreamBase + "/v1/embeddings", "sk-up", "upstream-emb", null, null);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "proj-a"))
                .thenReturn(Optional.of(cfg));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent("[{\"input\":\"a\"},{\"input\":\"b\"}]".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> proxy.proxyEmbeddings(request))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("JSON object");
    }

    @Test
    void passesThroughRetryAfterAndContentTypeBytes() {
        server.createContext("/v1/embeddings", exchange -> {
            byte[] body = "{\"error\":\"rate\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/problem+json");
            exchange.getResponseHeaders().add("Retry-After", "12");
            exchange.sendResponseHeaders(429, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig(
                "e1", "emb", ModelType.EMBEDDING,
                upstreamBase, "sk-up", "upstream-emb", null, null);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, "proj-a"))
                .thenReturn(Optional.of(cfg));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent("{\"input\":\"hi\"}".getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = proxy.proxyEmbeddings(request);

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("12");
        assertThat(response.getHeaders().getContentType().toString())
                .contains("application/problem+json");
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).contains("rate");
    }

    @Test
    void ocrOpenaiForwardsChatCompletions() {
        AtomicReference<String> seenBody = new AtomicReference<>();
        server.createContext("/v1/chat/completions", exchange -> {
            seenBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"hi\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig(
                "o1", "ocr", ModelType.OCR, upstreamBase, "sk-up", "upstream-ocr", null, null);
        cfg.setOcrStyle(OcrStyle.OPENAI);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "proj-a"))
                .thenReturn(Optional.of(cfg));

        String req = "{\"model\":\"ocr\",\"messages\":[{\"role\":\"user\",\"content\":["
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + OcrUpstreamSupport.tinyPngDataUrl()
                + "\"}},{\"type\":\"text\",\"text\":\"OCR:\"}]}]}";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent(req.getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = proxy.proxyOcr(request);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(seenBody.get()).contains("\"model\":\"upstream-ocr\"");
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).contains("hi");
    }

    @Test
    void ocrMultipartMapsEnvelopeToChatCompletion() {
        server.createContext("/invoke", exchange -> {
            byte[] body = "{\"status\":200,\"message\":\"ok\",\"data\":{\"pre\":[\"公司代码\",\"公司名称\"]}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig(
                "o1", "ocr", ModelType.OCR, upstreamBase + "/invoke", "sk-up", "base-ocr", null, null);
        cfg.setOcrStyle(OcrStyle.MULTIPART);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "proj-a"))
                .thenReturn(Optional.of(cfg));

        String req = "{\"model\":\"ocr\",\"messages\":[{\"role\":\"user\",\"content\":["
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + OcrUpstreamSupport.tinyPngDataUrl()
                + "\"}}]}]}";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent(req.getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = proxy.proxyOcr(request);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        String body = new String(response.getBody(), StandardCharsets.UTF_8);
        assertThat(body).contains("chat.completion");
        assertThat(body).contains("公司代码");
    }

    @Test
    void ocrMissingAliasIs503() {
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "proj-a"))
                .thenReturn(Optional.empty());
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent("{}".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> proxy.proxyOcr(request))
                .isInstanceOf(VastCortexLLMUnavailableException.class);
    }

    @Test
    void ocrMultipartBusinessFailureMapsTo502() {
        server.createContext("/invoke", exchange -> {
            byte[] body = "{\"status\":400,\"message\":\"图片格式不支持\",\"data\":{}}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig(
                "o1", "ocr", ModelType.OCR, upstreamBase + "/invoke", "sk-up", "base-ocr", null, null);
        cfg.setOcrStyle(OcrStyle.MULTIPART);
        cfg.setEnabled(true);
        when(systemModelService.assignedForProject(SystemModelAliases.OCR, "proj-a"))
                .thenReturn(Optional.of(cfg));

        String req = "{\"model\":\"ocr\",\"messages\":[{\"role\":\"user\",\"content\":["
                + "{\"type\":\"image_url\",\"image_url\":{\"url\":\"" + OcrUpstreamSupport.tinyPngDataUrl()
                + "\"}}]}]}";
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setContent(req.getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> proxy.proxyOcr(request))
                .isInstanceOf(VastCortexException.class)
                .satisfies(ex -> {
                    VastCortexException ve = (VastCortexException) ex;
                    assertThat(ve.getErrorCode()).isEqualTo(VastCortexErrorCode.LLM_UPSTREAM_REJECTED);
                    assertThat(ve.getMessage()).contains("图片格式不支持");
                });
    }
}
