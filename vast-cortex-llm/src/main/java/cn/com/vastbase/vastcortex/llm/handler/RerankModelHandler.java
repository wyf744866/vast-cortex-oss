package cn.com.vastbase.vastcortex.llm.handler;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.http.ProbeHttp;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.support.ProviderHeaders;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Rerank：登记形状校验 + Cohere/Jina 兼容连通探针（默认 {@code /v1/rerank}；absolute 打完整端点）。
 * 本进程仍不构建 ModelRuntime。
 */
@Component
public class RerankModelHandler implements ModelTypeHandler {

    private static final Logger log = LoggerFactory.getLogger(RerankModelHandler.class);

    private static final String NOT_IMPLEMENTED = "rerank model type is not implemented yet";
    /** 点测用 query / document 占位文本。 */
    private static final String PROBE_QUERY = "ping";

    private final HttpClient httpClient = ProbeHttp.createClient();

    @Override
    public ModelType type() {
        return ModelType.RERANK;
    }

    @Override
    public void validate(ModelConfig cfg) {
        if (cfg == null) {
            throw new VastCortexBadRequestException("rerank model config is required");
        }
        if (cfg.getModelType() != ModelType.RERANK) {
            throw new VastCortexBadRequestException(
                    "RerankModelHandler expects modelType=rerank, got " + cfg.getModelType());
        }
        if (StringUtils.isBlank(cfg.getBaseUrl())) {
            throw new VastCortexBadRequestException("rerank baseUrl is required");
        }
        if (StringUtils.isBlank(cfg.getModel())) {
            throw new VastCortexBadRequestException("rerank model is required");
        }
        UpstreamEndpoint.validateResolvable(cfg);
    }

    /**
     * 真探针：按 pathStyle 解析最终地址后 POST，要求 2xx 且 results 非空并含 relevance_score。
     */
    public ProbeAttempt probeConnectivity(ModelConfig cfg) {
        validate(cfg);
        String url = null;
        String json = null;
        try {
            url = UpstreamEndpoint.forRerank(cfg).fullUrl();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", cfg.getModel());
            body.put("query", PROBE_QUERY);
            body.put("documents", List.of(PROBE_QUERY));
            body.put("top_n", 1);
            json = JsonUtils.toJson(body);

            Map<String, String> headers = ProviderHeaders.mergeIntoOutbound(
                    cfg.getHeaders(), cfg.getApiKey());
            ProbeAttempt attempt = ProbeHttp.postJson(httpClient, url, json, headers, this::parseRerankBody);
            if (!attempt.isSuccess()) {
                log.warn("rerank probe failed: modelId={}, url={}, requestBody={}, status={}, detail={}",
                        cfg.getId(), url, json, attempt.getStatus(), attempt.getMessage());
            }
            return attempt;
        } catch (VastCortexBadRequestException e) {
            String detail = e.getMessage() == null ? "invalid baseUrl" : e.getMessage();
            log.warn("rerank probe failed: modelId={}, url={}, requestBody={}, detail={}",
                    cfg.getId(), url, json, detail);
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, detail);
        } catch (IllegalArgumentException e) {
            log.warn("rerank probe failed: modelId={}, url={}, requestBody={}, detail=invalid baseUrl",
                    cfg.getId(), url, json);
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "invalid baseUrl");
        }
    }

    private ProbeAttempt parseRerankBody(String body) {
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        if (root.isEmpty()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "unparseable rerank response");
        }
        Object resultsObj = root.get("results");
        if (!(resultsObj instanceof List<?> results) || results.isEmpty()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "rerank results empty");
        }
        Object first = results.get(0);
        if (!(first instanceof Map<?, ?> firstMap)) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "rerank result not object");
        }
        if (!firstMap.containsKey("relevance_score") && !firstMap.containsKey("relevanceScore")) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "missing relevance_score");
        }
        return ProbeAttempt.ok(null);
    }

    @Override
    public ModelRuntime build(ModelConfig cfg) {
        throw new VastCortexBadRequestException(NOT_IMPLEMENTED);
    }

    @Override
    public ModelRuntime verify(ModelRuntime runtime) {
        throw new VastCortexBadRequestException(NOT_IMPLEMENTED);
    }
}
