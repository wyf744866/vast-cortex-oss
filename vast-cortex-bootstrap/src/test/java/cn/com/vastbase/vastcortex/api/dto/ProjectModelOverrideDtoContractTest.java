package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.OverrideCell;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 覆盖 DTO 的 JSON 键契约：五键必须是 default / vision / embedding / rerank / ocr。
 *
 * <p>防再犯：Java 字段名带 Model / Target 后缀，漏 {@code @JsonProperty} 时 Jackson 按
 * getter 名（如 embeddingModel）收发，前端键会被静默丢弃——编辑器整行 PUT 的语义下，
 * 丢键即「清除该覆盖」，改一个 chat 格子会连带清掉 inference 覆盖。
 */
class ProjectModelOverrideDtoContractTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void writeRequestBindsFrontendKeys() throws Exception {
        ProjectModelOverrideWriteRequest request = mapper.readValue(
                "{\"default\":\"fast\",\"vision\":null,\"embedding\":\"e2\",\"rerank\":null,\"ocr\":null}",
                ProjectModelOverrideWriteRequest.class);

        assertEquals("fast", request.getDefaultTarget());
        assertEquals("e2", request.getEmbeddingModel());
        assertNull(request.getVisionTarget());
        assertNull(request.getRerankModel());
        assertNull(request.getOcrModel());
    }

    @Test
    void responseSerializesFrontendKeys() {
        ProjectModelOverrides row = new ProjectModelOverrides(
                "ai-ops",
                new OverrideCell("fast", "fast", true),
                null,
                new OverrideCell("e2", "BGE-M3", true),
                null,
                null);

        JsonNode node = mapper.valueToTree(ProjectModelOverrideResponse.from(row));

        // 与矩阵行 models 段同构（嵌套），五键映射唯一归属 ModelsView.of
        assertEquals("ai-ops", node.path("project").asText());
        JsonNode models = node.path("models");
        assertEquals("fast", models.path("default").path("value").asText());
        assertEquals("e2", models.path("embedding").path("value").asText());
        assertEquals("BGE-M3", models.path("embedding").path("label").asText());
        assertTrue(models.path("vision").isNull());
        assertFalse(models.has("embeddingModel"));
        assertFalse(models.has("defaultModel"));
    }
}
