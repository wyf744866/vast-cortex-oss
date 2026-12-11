package cn.com.vastbase.vastcortex.agent.context;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单次 {@code agent.call} 的知识检索过滤上下文，写入 {@link io.agentscope.core.agent.RuntimeContext}。
 */
public final class KnowledgeCallContext {

    private final Map<String, String> filters;

    public KnowledgeCallContext(Map<String, String> filters) {
        if (filters == null || filters.isEmpty()) {
            this.filters = Map.of();
        } else {
            this.filters = Map.copyOf(filters);
        }
    }

    public String filter(String key) {
        if (key == null || filters.isEmpty()) {
            return "";
        }
        String value = filters.get(key);
        if (value == null) {
            return "";
        }
        return value;
    }

    /**
     * 按语料库声明的 filterKeys 抽取本次检索可用维度。
     */
    public Map<String, String> filtersForCorpus(List<String> filterKeys) {
        if (filterKeys == null || filterKeys.isEmpty() || filters.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String key : filterKeys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            String value = filters.get(key);
            if (value != null && !value.isBlank()) {
                out.put(key, value.trim());
            }
        }
        return Map.copyOf(out);
    }
}
