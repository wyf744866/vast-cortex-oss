package cn.com.vastbase.vastcortex.llm.gateway.ocr;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DefaultOcrGatewayTest {

    @Test
    void unavailableWhenOcrAliasMissing() {
        DefaultOcrGateway gateway = new DefaultOcrGateway(new StubSystemModels(null), new LlmProperties());

        assertFalse(gateway.available());
        VastCortexLLMUnavailableException ex = assertThrows(
                VastCortexLLMUnavailableException.class,
                () -> gateway.recognize(OcrUpstreamSupport.tinyPngBytes()));
        assertTrue(ex.getMessage().contains(OcrGatewayConstants.UNCONFIGURED_MESSAGE));
    }

    @Test
    void recognizeOpenaiImage() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = "{\"choices\":[{\"message\":{\"content\":\"识别结果\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ModelConfig config = ocr("http://127.0.0.1:" + port, OcrStyle.OPENAI);
            DefaultOcrGateway gateway = new DefaultOcrGateway(new StubSystemModels(config), new LlmProperties());

            assertTrue(gateway.available());
            assertEquals("识别结果", gateway.recognize(OcrUpstreamSupport.tinyPngBytes()));
            assertTrue(requestBody.get().contains("image_url"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void recognizeMultipartEnvelope() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/invoke", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] body = "{\"status\":200,\"data\":{\"pre\":\"表格文字\"}}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ModelConfig config = ocr("http://127.0.0.1:" + port + "/invoke", OcrStyle.MULTIPART);
            DefaultOcrGateway gateway = new DefaultOcrGateway(new StubSystemModels(config), new LlmProperties());

            assertEquals("表格文字", gateway.recognize(OcrUpstreamSupport.tinyPngBytes()));
        } finally {
            server.stop(0);
        }
    }

    private static ModelConfig ocr(String baseUrl, OcrStyle style) {
        ModelConfig config = new ModelConfig(
                "id", "ocr", ModelType.OCR, baseUrl, "sk", "ocr-model", null, null);
        config.setOcrStyle(style);
        config.setEnabled(true);
        return config;
    }

    /** 仅实现 {@link #assigned(String)}，避免依赖 Mockito inline agent。 */
    private static final class StubSystemModels implements SystemModelService {

        private final ModelConfig ocr;

        private StubSystemModels(ModelConfig ocr) {
            this.ocr = ocr;
        }

        @Override
        public List<SystemModel> list() {
            return List.of();
        }

        @Override
        public Optional<ModelConfig> assigned(String alias) {
            if (SystemModelAliases.OCR.equals(alias)) {
                return Optional.ofNullable(ocr);
            }
            return Optional.empty();
        }

        @Override
        public List<String> aliases() {
            return List.of();
        }

        @Override
        public List<ModelConfig> gatewayChain(String alias) {
            return List.of();
        }

        @Override
        public List<ModelConfig> gatewayChain(String alias, String project) {
            return List.of();
        }

        @Override
        public Optional<ModelConfig> usableCatalogModel(String modelId) {
            return Optional.empty();
        }

        @Override
        public Optional<ModelConfig> assignedForProject(String inferenceAlias, String project) {
            return assigned(inferenceAlias);
        }

        @Override
        public void assign(SystemModelSpec spec) {
        }

        @Override
        public void create(SystemModelSpec spec) {
        }

        @Override
        public void remove(String alias) {
        }

        @Override
        public void releaseModel(String modelId) {
        }
    }
}
