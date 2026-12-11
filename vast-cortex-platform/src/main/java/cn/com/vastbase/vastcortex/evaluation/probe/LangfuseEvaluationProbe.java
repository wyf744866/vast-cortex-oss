package cn.com.vastbase.vastcortex.evaluation.probe;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.http.ProbeHttp;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Langfuse 项目列表探针：GET /api/public/projects，Basic publicKey:secretKey。
 * 不以 /api/public/health 作主判定。
 */
@Component
public class LangfuseEvaluationProbe {

    private static final Logger log = LoggerFactory.getLogger(LangfuseEvaluationProbe.class);

    private static final String PROJECTS_PATH = "/api/public/projects";

    private final HttpClient httpClient = ProbeHttp.createClient();

    public ProbeAttempt probe(String baseUrl, String publicKey, String secretKey) {
        if (baseUrl == null || baseUrl.isBlank()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "baseUrl is blank");
        }
        try {
            String url = HttpUtils.joinUrl(baseUrl, PROJECTS_PATH);
            String basic = buildBasic(publicKey, secretKey);
            Map<String, String> headers = null;
            if (basic != null) {
                headers = new LinkedHashMap<>();
                headers.put("Authorization", "Basic " + basic);
            }
            return ProbeHttp.get(httpClient, url, headers, this::parseBody);
        } catch (IllegalArgumentException e) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "invalid baseUrl");
        }
    }

    private ProbeAttempt parseBody(String body) {
        // Langfuse 可能返回数组或 {data:[...]} / {projects:[...]}
        List<?> list = null;
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        if (!root.isEmpty()) {
            Object data = root.get("data");
            if (data instanceof List<?> dataList) {
                list = dataList;
            }
            if (list == null) {
                Object projects = root.get("projects");
                if (projects instanceof List<?> projectList) {
                    list = projectList;
                }
            }
        }
        if (list == null) {
            list = JsonUtils.fromJson(body, List.class);
        }
        if (list == null) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "unparseable projects response");
        }

        EvaluationProbeSummary summary = new EvaluationProbeSummary();
        List<EvaluationProbeSummary.ProjectItem> items = new ArrayList<>();
        for (Object entry : list) {
            if (!(entry instanceof Map<?, ?> map)) {
                continue;
            }
            String id = ProbeHttp.stringField(map, "id");
            String name = ProbeHttp.stringField(map, "name");
            if (id == null && name == null) {
                continue;
            }
            EvaluationProbeSummary.ProjectItem item = new EvaluationProbeSummary.ProjectItem(id, name);
            Object orgObj = map.get("organization");
            if (orgObj instanceof Map<?, ?> orgMap) {
                item.setOrganizationId(ProbeHttp.stringField(orgMap, "id"));
                item.setOrganizationName(ProbeHttp.stringField(orgMap, "name"));
            }
            items.add(item);
        }
        summary.setProjects(items);
        summary.setTotal(items.size());
        log.debug("langfuse probe ok: projects={}", items.size());
        return ProbeAttempt.ok(JsonUtils.toJson(summary));
    }

    private static String buildBasic(String publicKey, String secretKey) {
        String pk = publicKey == null ? "" : publicKey;
        String sk = secretKey == null ? "" : secretKey;
        if (pk.isBlank() && sk.isBlank()) {
            return null;
        }
        String raw = pk + ":" + sk;
        return Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
