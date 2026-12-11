package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 三个管理面响应的探活字段经 {@code @JsonUnwrapped ProbeView} 平铺为顶层键：
 * JSON 契约与字段平铺时代一致，前端按顶层 probeStatus 等读取。
 * 同时锁定「探活字段 → 响应字段」映射唯一归属 {@link ProbeView#of}。
 */
class ProbeViewContractTest {

    // 与 Spring 生产环境一致：注册 JavaTimeModule 并按 ISO 输出
    private final ObjectMapper mapper = new ObjectMapper()
            .findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void knowledgeResponseFlattensProbeView() {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.getProbe().setProbeStatus(ProbeStatus.OK);
        connection.getProbe().setProbeSummary("{\"datasets\":[]}");
        connection.getProbe().setLastOkAt(Instant.EPOCH);

        JsonNode node = mapper.valueToTree(RemoteKnowledgeResponse.from(connection, "sk"));

        assertEquals("OK", node.path("probeStatus").asText());
        assertEquals("AVAILABLE", node.path("summaryStatus").asText());
        assertEquals("1970-01-01T00:00:00Z", node.path("lastOkAt").asText());
        // 平铺后不得出现嵌套的 probe 包装对象
        assertFalse(node.has("probe"));
    }

    @Test
    void mcpResponseFlattensProbeView() {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.getProbe().setProbeStatus(ProbeStatus.UNPROBED);

        JsonNode node = mapper.valueToTree(RemoteMcpResponse.from(endpoint, null));

        assertEquals("UNPROBED", node.path("probeStatus").asText());
        assertEquals("NONE", node.path("summaryStatus").asText());
        assertFalse(node.has("probe"));
    }

    @Test
    void evaluationResponseFlattensProbeView() {
        EvaluationConnection connection = new EvaluationConnection();
        connection.getProbe().setProbeStatus(ProbeStatus.OK);

        JsonNode node = mapper.valueToTree(EvaluationResponse.from(connection, "sk-plain"));

        assertEquals("OK", node.path("probeStatus").asText());
        assertEquals("UNAVAILABLE", node.path("summaryStatus").asText());
        assertFalse(node.has("probe"));
    }
}
