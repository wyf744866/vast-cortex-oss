package cn.com.vastbase.vastcortex.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 管理面与 runtime 共用响应的 projects 字段序列化契约：
 * runtime 装配路径（of(...) 不填 projects）序列化不得出现该字段——
 * proposal 要求 knowledge[] / mcpServers[] 字段结构不变；管理面仅在非空时携带。
 */
class RemoteResourceResponseProjectsTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void knowledgeRuntimeAssemblyOmitsProjects() {
        RemoteKnowledgeResponse row = RemoteKnowledgeResponse.of(
                "kb-1", "rag-main", "ragflow", "https://rag.example", "sk-plain", true);

        JsonNode node = mapper.valueToTree(row);

        assertFalse(node.has("projects"));
    }

    @Test
    void knowledgeAdminAnnotationIsSerializedWhenPresent() {
        RemoteKnowledgeResponse row = RemoteKnowledgeResponse.of(
                "kb-1", "rag-main", "ragflow", "https://rag.example", "****", true);
        row.setProjects(List.of("ai-ops"));

        JsonNode node = mapper.valueToTree(row);

        assertTrue(node.has("projects"));
        assertEquals("ai-ops", node.path("projects").get(0).asText());
    }

    @Test
    void mcpRuntimeAssemblyOmitsProjects() {
        RemoteMcpResponse row = RemoteMcpResponse.of(
                "mcp-1", "mcp-main", null, "https://mcp.example", "http", 30, null, "sk", true);

        JsonNode node = mapper.valueToTree(row);

        assertFalse(node.has("projects"));
    }

    @Test
    void mcpAdminAnnotationIsSerializedWhenPresent() {
        RemoteMcpResponse row = RemoteMcpResponse.of(
                "mcp-1", "mcp-main", null, "https://mcp.example", "http", 30, null, "****", true);
        row.setProjects(List.of("ai-ops"));

        JsonNode node = mapper.valueToTree(row);

        assertTrue(node.has("projects"));
        assertEquals("ai-ops", node.path("projects").get(0).asText());
    }
}
