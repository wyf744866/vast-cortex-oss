package cn.com.vastbase.vastcortex.rag.api;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 检索调用方策略：区分常规检索（filter 全可选）与严格调用方（缺 {@code target_version} 则 miss，
 * 如手册 eval——金标漏写版本应暴露为未命中，而非被兜底掩盖）。
 * convert 手册入口不走本策略：其版本兜底（空→最新、清单外→最近）收口在
 * {@code HandbookSearchTool.resolveEffectiveVersion}，进检索前已保证版本有效。
 */
public record SearchPolicy(boolean requireAllFilters, Set<String> requiredFilters) {

    public static final SearchPolicy DEFAULT = new SearchPolicy(false, Set.of());

    public static final SearchPolicy CONVERT_MANUAL =
            new SearchPolicy(true, Set.of("target_version"));

    public SearchPolicy {
        if (requiredFilters == null || requiredFilters.isEmpty()) {
            requiredFilters = Set.of();
        } else {
            requiredFilters = Collections.unmodifiableSet(new HashSet<>(requiredFilters));
        }
    }

    /**
     * {@code true} 表示必填 filter 缺失或空白，调用方应直接 miss。
     */
    public boolean violatesRequiredFilters(Map<String, String> filters) {
        if (!requireAllFilters) {
            return false;
        }
        if (filters == null || filters.isEmpty()) {
            return !requiredFilters.isEmpty();
        }
        for (String key : requiredFilters) {
            String value = filters.get(key);
            if (value == null || value.isBlank()) {
                return true;
            }
        }
        return false;
    }
}
