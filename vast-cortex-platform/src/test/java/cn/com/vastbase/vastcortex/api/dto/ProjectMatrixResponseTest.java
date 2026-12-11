package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.OverrideCell;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 矩阵行 models 视图的 JSON 键契约：五键 default / vision / embedding / rerank / ocr。
 * Overview 矩阵与 API Key 详情按这组键渲染，漏 {@code @JsonProperty} 会让 inference 列永远显示「默认」。
 */
class ProjectMatrixResponseTest {

    @Test
    void modelsViewSerializesFiveOverrideKeys() {
        ProjectMatrixResponse row = ProjectMatrixResponse.of(
                "ai-ops",
                "k1",
                new ProjectModelOverrides(
                        "ai-ops",
                        new OverrideCell("fast", "fast", true),
                        null,
                        null,
                        new OverrideCell("r2", "Jina", false),
                        null),
                List.of(),
                List.of(),
                List.of());

        JsonNode models = new ObjectMapper().valueToTree(row).path("models");

        assertEquals("fast", models.path("default").path("value").asText());
        assertEquals("r2", models.path("rerank").path("value").asText());
        assertFalse(models.path("rerank").path("usable").asBoolean());
        assertTrue(models.path("embedding").isNull());
        assertTrue(models.path("ocr").isNull());
        assertFalse(models.has("rerankModel"));
        assertFalse(models.has("defaultModel"));
    }
}
