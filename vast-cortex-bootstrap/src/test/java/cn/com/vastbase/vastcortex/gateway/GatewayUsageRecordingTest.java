package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.proxy.GatewayRateLimiter;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.platform.usage.dto.GatewayUsageWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.service.GatewayUsageLogService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 推理网关记账：OCR 无 usage 仍落行且 token 为 NULL；写库失败不改变主响应。
 */
class GatewayUsageRecordingTest {

    private HttpServer server;
    private String upstreamBase;
    private final List<GatewayUsageWriteRequest> recorded = new ArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        upstreamBase = "http://127.0.0.1:" + server.getAddress().getPort();
        recorded.clear();
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void ocrWithoutUsageRecordsNullTokens() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        InferenceGatewayProxy proxy = proxyWithRecorder(ocrConfig(), capturingService());
        MockHttpServletRequest request = ocrRequest();
        proxy.proxyOcr(request);
        assertEquals(1, recorded.size());
        GatewayUsageWriteRequest row = recorded.get(0);
        assertEquals("ocr", row.getEndpoint());
        assertEquals("SUCCESS", row.getStatus());
        assertNull(row.getPromptTokens());
        assertNull(row.getCompletionTokens());
        assertNull(row.getTotalTokens());
        assertEquals("proj-a", row.getApiKeyName());
        assertFalse(String.valueOf(row.getApiKeyName()).startsWith("vc_"));
    }

    @Test
    void writeFailureDoesNotFailOcr() {
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] body = "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"ok\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        GatewayUsageLogService broken = mock(GatewayUsageLogService.class);
        doThrow(new RuntimeException("db down")).when(broken).recordAsync(any());
        InferenceGatewayProxy proxy = proxyWithRecorder(ocrConfig(), broken);
        assertEquals(200, proxy.proxyOcr(ocrRequest()).getStatusCode().value());
    }

    @Test
    void unboundAliasRecordsFailure() {
        SystemModelService models = mock(SystemModelService.class);
        when(models.assignedForProject(SystemModelAliases.RERANK, "proj-a")).thenReturn(Optional.empty());
        InferenceGatewayProxy proxy = new InferenceGatewayProxy(
                models, new GatewayRateLimiter(), props(), recorder(capturingService()));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_ID, "kid");
        request.setContent("{}".getBytes(StandardCharsets.UTF_8));
        assertThrows(VastCortexLLMUnavailableException.class, () -> proxy.proxyRerank(request));
        assertEquals(1, recorded.size());
        assertEquals("FAILED", recorded.get(0).getStatus());
        assertEquals(503, recorded.get(0).getHttpStatus());
    }

    private InferenceGatewayProxy proxyWithRecorder(ModelConfig config, GatewayUsageLogService service) {
        SystemModelService models = mock(SystemModelService.class);
        when(models.assignedForProject(SystemModelAliases.OCR, "proj-a")).thenReturn(Optional.of(config));
        return new InferenceGatewayProxy(models, new GatewayRateLimiter(), props(), recorder(service));
    }

    private GatewayUsageRecorder recorder(GatewayUsageLogService service) {
        return new GatewayUsageRecorder(service, new ObjectMapper());
    }

    private GatewayUsageLogService capturingService() {
        GatewayUsageLogService service = mock(GatewayUsageLogService.class);
        doAnswer(invocation -> {
            recorded.add(invocation.getArgument(0));
            return null;
        }).when(service).recordAsync(any());
        return service;
    }

    private ModelConfig ocrConfig() {
        ModelConfig cfg = new ModelConfig(
                "o1", "ocr-model", ModelType.OCR, upstreamBase, "sk", "ocr-up", null, null);
        cfg.setEnabled(true);
        return cfg;
    }

    private static MockHttpServletRequest ocrRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_PROJECT, "proj-a");
        request.setAttribute(ApiKeyAuditSupport.ATTR_API_KEY_ID, "kid");
        request.setContent("{\"model\":\"ocr\"}".getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private static LlmProperties props() {
        LlmProperties props = new LlmProperties();
        props.setGatewayRateLimitPerMinute(0);
        return props;
    }
}
