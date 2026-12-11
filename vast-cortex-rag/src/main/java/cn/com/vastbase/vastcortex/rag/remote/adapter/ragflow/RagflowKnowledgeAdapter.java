package cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.http.ProbeHttp;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDataset;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeType;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalRequest;
import cn.com.vastbase.vastcortex.rag.remote.probe.KnowledgeProbeSummary;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RAGFlow 适配器：探活 / 列数据集 / 检索；并入原 {@code RagflowKnowledgeProbe} 解析逻辑。
 */
@Component
public class RagflowKnowledgeAdapter implements RemoteKnowledgeAdapter {

    private static final Logger log = LoggerFactory.getLogger(RagflowKnowledgeAdapter.class);

    private static final String DATASETS_PATH = "/api/v1/datasets";
    private static final String RETRIEVAL_PATH = "/api/v1/retrieval";

    /** 探活摘要最多收录的数据集条数；后续可转 {@code @Value}。 */
    private static final int SUMMARY_MAX_DATASETS = 50;

    public static final double VECTOR_SIMILARITY_WEIGHT_DEFAULT = 0.3;
    /** RAGFlow extra 唯一合法键。 */
    public static final String EXTRA_VECTOR_SIMILARITY_WEIGHT = "vectorSimilarityWeight";
    private static final String EXTRA_UNSUPPORTED = "unsupported retrievalConfig.extra key for ragflow: ";

    private final HttpClient httpClient = ProbeHttp.createClient();

    @Override
    public String type() {
        return RemoteKnowledgeType.RAGFLOW.getValue();
    }

    @Override
    public ProbeAttempt probe(RemoteKnowledgeConnection connection) {
        String baseUrl = connection == null ? null : connection.getBaseUrl();
        String apiKey = connection == null ? null : connection.getApiKey();
        if (baseUrl == null || baseUrl.isBlank()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "baseUrl is blank");
        }
        try {
            String url = HttpUtils.joinUrl(baseUrl, DATASETS_PATH + "?page=1&page_size=" + SUMMARY_MAX_DATASETS);
            return ProbeHttp.get(httpClient, url, authHeaders(apiKey), this::parseProbeBody);
        } catch (IllegalArgumentException e) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "invalid baseUrl");
        }
    }

    @Override
    public RemoteDatasetPage listDatasets(RemoteKnowledgeConnection connection, RemoteDatasetQuery query) {
        RemoteDatasetQuery q = query == null ? new RemoteDatasetQuery() : query;
        int page = Math.max(q.getPage(), 1);
        int pageSize = q.getPageSize();
        if (pageSize < 1) {
            pageSize = RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_DEFAULT;
        }
        if (pageSize > RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_MAX) {
            pageSize = RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_MAX;
        }
        String baseUrl = connection.getBaseUrl();
        try {
            StringBuilder path = new StringBuilder(DATASETS_PATH);
            path.append("?page=").append(page);
            path.append("&page_size=").append(pageSize);
            // 口径：走 name= 精确匹配，兼容新旧 RAGFlow；不用 keywords=（旧版 ≤0.20.x 无此参数）。
            if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
                path.append("&name=").append(URLEncoder.encode(q.getKeyword().trim(), StandardCharsets.UTF_8));
            }
            String url = HttpUtils.joinUrl(baseUrl, path.toString());
            HttpUtils.HttpResult result = HttpUtils.get(
                    httpClient, url, authHeaders(connection.getApiKey()), RemoteKnowledgeDefaults.DATASET_LIST_TIMEOUT);
            return parseDatasetPage(result);
        } catch (IllegalArgumentException e) {
            throw RemoteKnowledgeUnavailableException.upstream("invalid baseUrl");
        } catch (HttpTimeoutException e) {
            throw RemoteKnowledgeUnavailableException.upstream("timeout");
        } catch (IOException e) {
            throw RemoteKnowledgeUnavailableException.upstream(HttpUtils.exceptionMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw RemoteKnowledgeUnavailableException.upstream("interrupted");
        }
    }

    @Override
    public List<RemoteHit> retrieve(RemoteKnowledgeConnection connection, RemoteRetrievalRequest request) {
        RemoteRetrievalConfig config = request.getConfig();
        if (config == null) {
            config = effectiveConfig(null);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("question", request.getQuery());
        body.put("dataset_ids", request.getDatasetIds());
        body.put("page", 1);
        body.put("page_size", config.getTopK());
        body.put("similarity_threshold", config.getSimilarityThreshold());
        body.put("vector_similarity_weight", resolveVectorWeight(config.getExtra()));

        try {
            String url = HttpUtils.joinUrl(connection.getBaseUrl(), RETRIEVAL_PATH);
            HttpUtils.HttpResult result = HttpUtils.postJson(
                    httpClient,
                    url,
                    JsonUtils.toJson(body),
                    authHeaders(connection.getApiKey()),
                    RemoteKnowledgeDefaults.RETRIEVAL_TIMEOUT);
            return parseHits(result);
        } catch (IllegalArgumentException e) {
            throw RemoteKnowledgeUnavailableException.upstream("invalid baseUrl");
        } catch (HttpTimeoutException e) {
            throw RemoteKnowledgeUnavailableException.upstream("timeout");
        } catch (IOException e) {
            throw RemoteKnowledgeUnavailableException.upstream(HttpUtils.exceptionMessage(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw RemoteKnowledgeUnavailableException.upstream("interrupted");
        }
    }

    @Override
    public Map<String, Object> normalizeExtra(Map<String, Object> rawExtra) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (rawExtra == null || rawExtra.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, Object> entry : rawExtra.entrySet()) {
            String key = entry.getKey();
            if (key == null) {
                continue;
            }
            if (!EXTRA_VECTOR_SIMILARITY_WEIGHT.equals(key)) {
                throw new VastCortexBadRequestException(EXTRA_UNSUPPORTED + key);
            }
            Double weight = toUnitInterval(entry.getValue(), EXTRA_VECTOR_SIMILARITY_WEIGHT);
            out.put(EXTRA_VECTOR_SIMILARITY_WEIGHT, weight);
        }
        return out;
    }

    @Override
    public Map<String, Object> effectiveExtra(Map<String, Object> rawExtra) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (rawExtra != null) {
            out.putAll(rawExtra);
        }
        if (!out.containsKey(EXTRA_VECTOR_SIMILARITY_WEIGHT)) {
            out.put(EXTRA_VECTOR_SIMILARITY_WEIGHT, VECTOR_SIMILARITY_WEIGHT_DEFAULT);
        }
        return out;
    }

    private ProbeAttempt parseProbeBody(String body) {
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        if (root.isEmpty()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "unparseable response");
        }
        String businessFailure = businessCodeFailureOrNull(root);
        if (businessFailure != null) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, businessFailure);
        }

        KnowledgeProbeSummary summary = new KnowledgeProbeSummary();
        Object dataObj = root.get("data");
        List<KnowledgeProbeSummary.DatasetItem> items = new ArrayList<>();
        if (dataObj instanceof List<?> list) {
            int count = 0;
            for (Object entry : list) {
                if (count >= SUMMARY_MAX_DATASETS) {
                    break;
                }
                if (!(entry instanceof Map<?, ?> map)) {
                    continue;
                }
                String id = ProbeHttp.stringField(map, "id");
                String name = ProbeHttp.stringField(map, "name");
                if (id == null && name == null) {
                    continue;
                }
                KnowledgeProbeSummary.DatasetItem item = new KnowledgeProbeSummary.DatasetItem(id, name);
                item.setDocumentCount(ProbeHttp.intField(map, "document_count"));
                item.setChunkCount(ProbeHttp.intField(map, "chunk_count"));
                item.setDescription(ProbeHttp.stringField(map, "description"));
                item.setEmbeddingModel(ProbeHttp.stringField(map, "embedding_model"));
                items.add(item);
                count++;
            }
        }
        summary.setDatasets(items);

        int total = items.size();
        Object totalObj = root.get("total");
        if (totalObj == null) {
            totalObj = root.get("total_datasets");
        }
        if (totalObj instanceof Number n) {
            total = n.intValue();
        }
        summary.setTotal(total);
        log.debug("ragflow probe ok: datasets={}, total={}", items.size(), total);
        return ProbeAttempt.ok(JsonUtils.toJson(summary));
    }

    private RemoteDatasetPage parseDatasetPage(HttpUtils.HttpResult result) {
        Map<String, Object> root = requireOkJsonRoot(result);
        RemoteDatasetPage page = new RemoteDatasetPage();
        List<RemoteDataset> items = new ArrayList<>();
        Object dataObj = root.get("data");
        if (dataObj instanceof List<?> list) {
            for (Object entry : list) {
                if (!(entry instanceof Map<?, ?> map)) {
                    continue;
                }
                String id = ProbeHttp.stringField(map, "id");
                String name = ProbeHttp.stringField(map, "name");
                if (id == null && name == null) {
                    continue;
                }
                RemoteDataset ds = new RemoteDataset();
                ds.setId(id);
                ds.setName(name);
                ds.setDescription(ProbeHttp.stringField(map, "description"));
                ds.setDocumentCount(ProbeHttp.intField(map, "document_count"));
                ds.setChunkCount(ProbeHttp.intField(map, "chunk_count"));
                items.add(ds);
            }
        }
        page.setItems(items);
        int total = items.size();
        Object totalObj = root.get("total");
        if (totalObj == null) {
            totalObj = root.get("total_datasets");
        }
        if (totalObj instanceof Number n) {
            total = n.intValue();
        }
        page.setTotal(total);
        return page;
    }

    private List<RemoteHit> parseHits(HttpUtils.HttpResult result) {
        Map<String, Object> root = requireOkJsonRoot(result);
        Object dataObj = root.get("data");
        if (!(dataObj instanceof Map<?, ?> dataMap)) {
            throw RemoteKnowledgeUnavailableException.upstream("missing chunks");
        }
        Object chunksObj = dataMap.get("chunks");
        if (chunksObj == null) {
            throw RemoteKnowledgeUnavailableException.upstream("missing chunks");
        }
        if (!(chunksObj instanceof List<?> chunks)) {
            throw RemoteKnowledgeUnavailableException.upstream("missing chunks");
        }
        List<RemoteHit> hits = new ArrayList<>();
        for (Object entry : chunks) {
            if (!(entry instanceof Map<?, ?> map)) {
                continue;
            }
            RemoteHit hit = new RemoteHit();
            hit.setContent(ProbeHttp.stringField(map, "content"));
            String documentName = ProbeHttp.stringField(map, "document_keyword");
            if (documentName == null) {
                documentName = ProbeHttp.stringField(map, "document_name");
            }
            hit.setDocumentName(documentName);
            hit.setDatasetId(ProbeHttp.stringField(map, "dataset_id"));
            hit.setScore(doubleField(map, "similarity"));
            hits.add(hit);
        }
        return hits;
    }

    /** HTTP 失败态、不可解析 body、业务 code 非 0 → UnavailableException；通过则返回根对象。 */
    private static Map<String, Object> requireOkJsonRoot(HttpUtils.HttpResult result) {
        if (ProbeHttp.failureStatusOrNull(result.getStatusCode()) != null) {
            throw RemoteKnowledgeUnavailableException.upstream("HTTP " + result.getStatusCode());
        }
        Map<String, Object> root = JsonUtils.parseJsonObject(result.getBody());
        if (root.isEmpty()) {
            throw RemoteKnowledgeUnavailableException.upstream("unparseable response");
        }
        String failure = businessCodeFailureOrNull(root);
        if (failure != null) {
            throw RemoteKnowledgeUnavailableException.upstream(failure);
        }
        return root;
    }

    /**
     * 与探活同一口径：code==0 通过；缺 code 仅当有 data 时放行；否则失败。
     * 避免 {@code {"error":"..."}} 这类 200 被解析成空列表冒充成功。
     *
     * @return 失败原因；通过时返回 null
     */
    private static String businessCodeFailureOrNull(Map<String, Object> root) {
        Object codeObj = root.get("code");
        if (codeObj instanceof Number n) {
            if (n.intValue() != 0) {
                String message = ProbeHttp.stringField(root, "message");
                if (message == null) {
                    message = "business code=" + n.intValue();
                }
                return message;
            }
            return null;
        }
        if (codeObj != null) {
            return "business code invalid";
        }
        if (!root.containsKey("data")) {
            return "missing code and data";
        }
        return null;
    }

    private static double resolveVectorWeight(Map<String, Object> extra) {
        if (extra == null || !extra.containsKey(EXTRA_VECTOR_SIMILARITY_WEIGHT)) {
            return VECTOR_SIMILARITY_WEIGHT_DEFAULT;
        }
        Object raw = extra.get(EXTRA_VECTOR_SIMILARITY_WEIGHT);
        if (raw instanceof Number n) {
            return n.doubleValue();
        }
        return VECTOR_SIMILARITY_WEIGHT_DEFAULT;
    }

    private static Double toUnitInterval(Object raw, String fieldName) {
        if (raw == null) {
            throw new VastCortexBadRequestException(fieldName + " is required");
        }
        double value;
        if (raw instanceof Number n) {
            value = n.doubleValue();
        } else if (raw instanceof String s) {
            try {
                value = Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                throw new VastCortexBadRequestException(fieldName + " must be a number between 0 and 1");
            }
        } else {
            throw new VastCortexBadRequestException(fieldName + " must be a number between 0 and 1");
        }
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            throw new VastCortexBadRequestException(fieldName + " must be between 0 and 1");
        }
        return value;
    }

    private static Double doubleField(Map<?, ?> map, String key) {
        Object v = map.get(key);
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (v instanceof String s) {
            if (s.isBlank()) {
                return null;
            }
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private static Map<String, String> authHeaders(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return Map.of();
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + apiKey);
        return headers;
    }
}
