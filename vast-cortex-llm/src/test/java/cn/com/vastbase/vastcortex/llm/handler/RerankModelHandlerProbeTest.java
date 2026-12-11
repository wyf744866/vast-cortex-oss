package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class RerankModelHandlerProbeTest {

    private HttpServer server;
    private String baseUrl;
    private RerankModelHandler handler;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        handler = new RerankModelHandler();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void probeConnectivitySucceedsOnValidResults() {
        server.createContext("/v1/rerank", exchange -> {
            byte[] body = "{\"results\":[{\"index\":0,\"relevance_score\":0.9}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                baseUrl, "sk", "bge-rerank", null, null);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.isSuccess()).isTrue();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.OK);
    }

    @Test
    void probeConnectivityAbsoluteHitsCustomPath() {
        server.createContext("/v1/conmon-rerank", exchange -> {
            byte[] body = "{\"results\":[{\"index\":0,\"relevance_score\":0.9}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                baseUrl + "/v1/conmon-rerank", "sk", "bge-rerank", null, null);
        cfg.setPathStyle(PathStyle.ABSOLUTE);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.isSuccess()).isTrue();
    }

    @Test
    void probeConnectivityFailsOnEmptyResults() {
        server.createContext("/v1/rerank", exchange -> {
            byte[] body = "{\"results\":[]}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                baseUrl, "sk", "bge-rerank", null, null);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.isSuccess()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
    }

    @Test
    void probeConnectivityMapsUnauthorized() {
        server.createContext("/v1/rerank", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });

        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                baseUrl, "sk", "bge-rerank", null, null);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.AUTH_FAILED);
    }

    @Test
    void probeConnectivityMapsHttp5xxAsUnreachable() {
        server.createContext("/v1/rerank", exchange -> {
            exchange.sendResponseHeaders(502, -1);
            exchange.close();
        });

        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                baseUrl, "sk", "bge-rerank", null, null);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.UNREACHABLE);
    }

    @Test
    void probeConnectivityMapsInvalidBaseUrl() {
        ModelConfig cfg = new ModelConfig("r1", "rerank", ModelType.RERANK,
                "http://example.com/foo bar", "sk", "bge-rerank", null, null);
        ProbeAttempt attempt = handler.probeConnectivity(cfg);

        assertThat(attempt.isSuccess()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
        assertThat(attempt.getMessage()).contains("invalid baseUrl");
    }
}
