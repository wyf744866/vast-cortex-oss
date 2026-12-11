package cn.com.vastbase.vastcortex.agent.skill.catalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 技能 {@code metadata_json} 契约形状。缺省最保守：只读、无工具依赖。不按这些字段过滤技能。
 */
public final class SkillMetadata {

    public static final String SCHEMA_VERSION_KEY = "schemaVersion";
    public static final String MAX_CAPABILITY_KEY = "maxCapability";
    public static final String REQUIRED_TOOLS_KEY = "requiredTools";
    public static final String KNOWLEDGE_CORPORA_KEY = "knowledgeCorpora";
    public static final String TENANT_ID_KEY = "tenantId";
    public static final String ENABLED_KEY = "enabled";
    public static final String NAME_KEY = "name";
    public static final String DESCRIPTION_KEY = "description";

    public static final int DEFAULT_SCHEMA_VERSION = 1;
    public static final String DEFAULT_MAX_CAPABILITY = "read";

    private SkillMetadata() {
    }

    public static Map<String, Object> normalize(Map<String, Object> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw != null) {
            out.putAll(raw);
        }
        out.computeIfAbsent(SCHEMA_VERSION_KEY, k -> DEFAULT_SCHEMA_VERSION);
        Object cap = out.get(MAX_CAPABILITY_KEY);
        if (cap == null || cap.toString().isBlank()) {
            out.put(MAX_CAPABILITY_KEY, DEFAULT_MAX_CAPABILITY);
        }
        out.compute(REQUIRED_TOOLS_KEY, (k, v) -> v instanceof List<?> ? v : new ArrayList<String>());
        out.compute(KNOWLEDGE_CORPORA_KEY, (k, v) -> v instanceof List<?> ? v : new ArrayList<String>());
        out.computeIfAbsent(ENABLED_KEY, k -> Boolean.TRUE);
        return out;
    }

    public static boolean enabled(Map<String, Object> metadata) {
        Map<String, Object> n = normalize(metadata);
        Object v = n.get(ENABLED_KEY);
        if (v instanceof Boolean b) {
            return b;
        }
        if (v == null) {
            return true;
        }
        return Boolean.parseBoolean(v.toString());
    }

    /**
     * 解析 {@code knowledgeCorpora} 字符串列表；非法条目剔除。
     */
    public static List<String> knowledgeCorpora(Map<String, Object> metadata) {
        return stringList(metadata, KNOWLEDGE_CORPORA_KEY);
    }

    /**
     * 解析 {@code requiredTools} 字符串列表；缺省或非法时返回空列表。
     */
    public static List<String> requiredTools(Map<String, Object> metadata) {
        return stringList(metadata, REQUIRED_TOOLS_KEY);
    }

    private static List<String> stringList(Map<String, Object> metadata, String key) {
        Map<String, Object> n = normalize(metadata);
        Object raw = n.get(key);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : list) {
            if (item == null) {
                continue;
            }
            String value = item.toString().trim();
            if (value.isEmpty()) {
                continue;
            }
            out.add(value);
        }
        return List.copyOf(out);
    }
}
