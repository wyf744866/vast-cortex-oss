package cn.com.vastbase.vastcortex.common.utils;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LLM 输出 JSON 容错解析：契约是「失败返回空 Map，绝不返回 null」。
 * 核心回归点：模型输出字面 {@code null} 时 Jackson 反序列化结果为 Java null，
 * 若不归一会把 NPE 漏给调用方（如 TransformNode#parseStep4Output）。
 */
class JsonUtilsTest {

    @Test
    void nullLiteralParsesToEmptyMap() {
        Map<String, Object> parsed = JsonUtils.parseJsonObject("null");
        assertNotNull(parsed, "JSON null 字面量必须归一为空 Map，不得返回 null");
        assertTrue(parsed.isEmpty());
    }

    @Test
    void nullAndBlankParseToEmptyMap() {
        assertTrue(JsonUtils.parseJsonObject(null).isEmpty());
        assertTrue(JsonUtils.parseJsonObject("").isEmpty());
        assertTrue(JsonUtils.parseJsonObject("   \n\t ").isEmpty());
    }

    @Test
    void plainObjectParses() {
        Map<String, Object> parsed = JsonUtils.parseJsonObject("{\"ddl_type\": \"table\"}");
        assertEquals("table", parsed.get("ddl_type"));
    }

    @Test
    void markdownFencedObjectParses() {
        Map<String, Object> parsed = JsonUtils.parseJsonObject("""
                ```json
                {"result": "FAIL", "target_ddl": ""}
                ```
                """);
        assertEquals("FAIL", parsed.get("result"));
    }

    @Test
    void proseWithEmbeddedObjectParses() {
        Map<String, Object> parsed = JsonUtils.parseJsonObject(
                "转换结果如下：{\"need_manual\": [\"percent\"]} 请查收");
        assertEquals(java.util.List.of("percent"), parsed.get("need_manual"));
    }

    @Test
    void nonJsonParsesToEmptyMap() {
        assertTrue(JsonUtils.parseJsonObject("NULL 大写不是合法 JSON").isEmpty());
        assertTrue(JsonUtils.parseJsonObject("Exception: model 5xx").isEmpty());
    }
}
