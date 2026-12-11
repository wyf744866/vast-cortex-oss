package cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalRequest;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RagflowKnowledgeAdapterTest {

    private HttpServer server;
    private String baseUrl;
    private RagflowKnowledgeAdapter adapter;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        adapter = new RagflowKnowledgeAdapter();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void probeMapsSuccessWithDatasets() {
        server.createContext("/api/v1/datasets", exchange -> {
            byte[] body = ("{\"code\":0,\"data\":[{\"id\":\"d1\",\"name\":\"ds\","
                    + "\"document_count\":3,\"chunk_count\":120,\"description\":\"demo\","
                    + "\"embedding_model\":\"bge\"}],\"total\":1}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ProbeAttempt attempt = adapter.probe(connection());
        assertThat(attempt.isSuccess()).isTrue();
        assertThat(attempt.getSummaryJson()).contains("ds");
        assertThat(attempt.getSummaryJson()).contains("\"documentCount\":3");
        assertThat(attempt.getSummaryJson()).contains("\"chunkCount\":120");
    }

    @Test
    void probeMapsUnauthorized() {
        server.createContext("/api/v1/datasets", exchange -> {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
        });

        ProbeAttempt attempt = adapter.probe(connection());
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.AUTH_FAILED);
    }

    @Test
    void probeMapsBusinessCodeFailure() {
        server.createContext("/api/v1/datasets", exchange -> {
            byte[] body = "{\"code\":401,\"message\":\"auth\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        ProbeAttempt attempt = adapter.probe(connection());
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
    }

    @Test
    void probeMapsHttp5xxAsUnreachable() {
        server.createContext("/api/v1/datasets", exchange -> {
            exchange.sendResponseHeaders(503, -1);
            exchange.close();
        });

        ProbeAttempt attempt = adapter.probe(connection());
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.UNREACHABLE);
    }

    @Test
    void probeInvalidBaseUrlMapsToBadResponse() {
        RemoteKnowledgeConnection connection = connection();
        connection.setBaseUrl("http://example.com/foo bar");
        ProbeAttempt attempt = adapter.probe(connection);
        assertThat(attempt.isSuccess()).isFalse();
        assertThat(attempt.getStatus()).isEqualTo(ProbeStatus.BAD_RESPONSE);
        assertThat(attempt.getMessage()).contains("invalid baseUrl");
    }

    @Test
    void listDatasetsPaginates() {
        AtomicInteger seenPage = new AtomicInteger();
        server.createContext("/api/v1/datasets", exchange -> {
            String rawQuery = exchange.getRequestURI().getRawQuery();
            if (rawQuery != null && rawQuery.contains("page=2")) {
                seenPage.set(2);
            }
            byte[] body = ("{\"code\":0,\"data\":[{\"id\":\"d2\",\"name\":\"second\","
                    + "\"document_count\":1,\"chunk_count\":2}],\"total\":3}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        RemoteDatasetQuery query = new RemoteDatasetQuery();
        query.setPage(2);
        query.setPageSize(1);
        RemoteDatasetPage page = adapter.listDatasets(connection(), query);
        assertThat(seenPage.get()).isEqualTo(2);
        assertThat(page.getTotal()).isEqualTo(3);
        assertThat(page.getItems()).hasSize(1);
        assertThat(page.getItems().get(0).getName()).isEqualTo("second");
    }

    @Test
    void listDatasetsMapsKeywordToExactNameParam() {
        AtomicReference<String> seenQuery = new AtomicReference<>();
        server.createContext("/api/v1/datasets", exchange -> {
            seenQuery.set(exchange.getRequestURI().getRawQuery());
            byte[] body = "{\"code\":0,\"data\":[],\"total\":0}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        RemoteDatasetQuery query = new RemoteDatasetQuery();
        query.setKeyword("kb-alpha");
        adapter.listDatasets(connection(), query);

        assertThat(seenQuery.get()).contains("name=kb-alpha");
        assertThat(seenQuery.get()).doesNotContain("keywords=");
    }

    @Test
    void retrieveReturnsHits() {
        server.createContext("/api/v1/retrieval", exchange -> {
            byte[] body = ("{\"code\":0,\"data\":{\"chunks\":[{"
                    + "\"content\":\"hello world\","
                    + "\"document_keyword\":\"docA\","
                    + "\"dataset_id\":\"ds1\","
                    + "\"similarity\":0.91}]}}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        List<RemoteHit> hits = adapter.retrieve(connection(), retrievalRequest());
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).getContent()).isEqualTo("hello world");
        assertThat(hits.get(0).getDocumentName()).isEqualTo("docA");
        assertThat(hits.get(0).getDatasetId()).isEqualTo("ds1");
        assertThat(hits.get(0).getScore()).isEqualTo(0.91);
    }

    @Test
    void retrieveBusinessCodeFails() {
        server.createContext("/api/v1/retrieval", exchange -> {
            byte[] body = "{\"code\":102,\"message\":\"dataset missing\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        assertThatThrownBy(() -> adapter.retrieve(connection(), retrievalRequest()))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .hasMessageContaining("dataset missing");
    }

    @Test
    void retrieveMissingChunksFails() {
        server.createContext("/api/v1/retrieval", exchange -> {
            byte[] body = "{\"code\":0,\"data\":{}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        assertThatThrownBy(() -> adapter.retrieve(connection(), retrievalRequest()))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .hasMessageContaining("missing chunks");
    }

    @Test
    void retrieveNonJsonFails() {
        server.createContext("/api/v1/retrieval", exchange -> {
            byte[] body = "not-json".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        assertThatThrownBy(() -> adapter.retrieve(connection(), retrievalRequest()))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .hasMessageContaining("unparseable");
    }

    @Test
    void listDatasetsRejectsMissingCodeWithoutData() {
        server.createContext("/api/v1/datasets", exchange -> {
            byte[] body = "{\"error\":\"rate limited\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });

        assertThatThrownBy(() -> adapter.listDatasets(connection(), new RemoteDatasetQuery()))
                .isInstanceOf(RemoteKnowledgeUnavailableException.class)
                .hasMessageContaining("missing code and data");
    }

    @Test
    void normalizeExtraRejectsNaN() {
        assertThatThrownBy(() -> adapter.normalizeExtra(Map.of("vectorSimilarityWeight", "NaN")))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("vectorSimilarityWeight");
    }

    @Test
    void normalizeExtraRejectsUnknownKey() {
        assertThatThrownBy(() -> adapter.normalizeExtra(Map.of("rerankModel", "x")))
                .isInstanceOf(VastCortexBadRequestException.class)
                .hasMessageContaining("rerankModel");
    }

    @Test
    void normalizeExtraAcceptsVectorWeight() {
        Map<String, Object> out = adapter.normalizeExtra(Map.of("vectorSimilarityWeight", 0.4));
        assertThat(out).containsEntry("vectorSimilarityWeight", 0.4);
    }

    @Test
    void effectiveExtraFillsDefaultVectorWeight() {
        Map<String, Object> out = adapter.effectiveExtra(Map.of());
        assertThat(out).containsEntry(
                RagflowKnowledgeAdapter.EXTRA_VECTOR_SIMILARITY_WEIGHT,
                RagflowKnowledgeAdapter.VECTOR_SIMILARITY_WEIGHT_DEFAULT);
    }

    @Test
    void effectiveExtraKeepsExplicitVectorWeight() {
        Map<String, Object> out = adapter.effectiveExtra(Map.of("vectorSimilarityWeight", 0.7));
        assertThat(out).containsEntry("vectorSimilarityWeight", 0.7);
    }

    private RemoteKnowledgeConnection connection() {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setBaseUrl(baseUrl);
        connection.setApiKey("sk");
        connection.setType(RemoteKnowledgeType.RAGFLOW.getValue());
        connection.setEnabled(true);
        return connection;
    }

    private static RemoteRetrievalRequest retrievalRequest() {
        RemoteRetrievalRequest request = new RemoteRetrievalRequest();
        request.setQuery("q");
        request.setDatasetIds(List.of("ds1"));
        request.setConfig(RemoteRetrievalConfig.empty().effective());
        return request;
    }
}
