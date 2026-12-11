package cn.com.vastbase.vastcortex.common.utils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * JSON 工具类：容错解析 LLM 输出中的 JSON 对象。
 */
public final class JsonUtils {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern JSON_OBJECT = Pattern.compile("\\{[\\s\\S]*}");

    private JsonUtils() {
    }

    /**
     * 容错解析 LLM 输出中的首个 JSON 对象。
     * 支持 markdown 代码块包裹的 JSON，失败返回空 Map。
     */
    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JSON serialize failed: " + e.getMessage(), e);
        }
    }

    /** 反序列化；失败返回 empty。 */
    public static <T> T fromJson(String json, Class<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            return null;
        }
    }

    /** 反序列化泛型；失败返回 null。 */
    public static <T> T fromJson(String json, TypeReference<T> type) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, type);
        } catch (Exception e) {
            return null;
        }
    }

    public static Map<String, Object> parseJsonObject(String content) {
        if (content == null || content.isBlank()) {
            return Map.of();
        }
        String text = content.trim();
        if (text.startsWith("```")) {
            int start = text.indexOf('{');
            int end = text.lastIndexOf('}');
            if (start >= 0 && end > start) {
                text = text.substring(start, end + 1);
            }
        }
        try {
            Map<String, Object> parsed = MAPPER.readValue(text, new TypeReference<>() {
            });
            // 输入为 JSON 字面量 null 时 Jackson 成功反序列化为 Java null，须归一以兑现「不返回 null」契约
            return parsed != null ? parsed : Map.of();
        } catch (Exception first) {
            Matcher m = JSON_OBJECT.matcher(text);
            if (m.find()) {
                try {
                    return MAPPER.readValue(m.group(), new TypeReference<>() {
                    });
                } catch (Exception ignored) {
                    return Map.of();
                }
            }
            return Map.of();
        }
    }

    /**
     * 将 List&lt;?&gt; 转换为 List&lt;Map&lt;String, Object&gt;&gt;，过滤非 Map 元素。
     */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> castListOfMaps(List<?> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                out.add((Map<String, Object>) map);
            }
        }
        return out;
    }
}
