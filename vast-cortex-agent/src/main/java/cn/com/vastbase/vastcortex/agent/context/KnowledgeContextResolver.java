package cn.com.vastbase.vastcortex.agent.context;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 从请求头与站点缺省解析知识检索 filters（全可选）。
 */
@Component
public class KnowledgeContextResolver {

    private static final String GENERIC_FILTER_HEADER_PREFIX = "x-filter-";

    private final AgentProperties agentProperties;
    private final RagProperties ragProperties;

    public KnowledgeContextResolver(AgentProperties agentProperties, RagProperties ragProperties) {
        this.agentProperties = agentProperties;
        this.ragProperties = ragProperties;
    }

    public KnowledgeCallContext resolve(Map<String, String> requestHeaders) {
        Map<String, String> filters = new LinkedHashMap<>();
        Map<String, String> defaults = ragProperties.getDefaultFilters().getValues();
        if (defaults != null) {
            for (Map.Entry<String, String> entry : defaults.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isBlank()) {
                    continue;
                }
                filters.put(entry.getKey().trim(), entry.getValue().trim());
            }
        }
        if (requestHeaders != null) {
            applyGenericFilterHeaders(filters, requestHeaders);
            Map<String, String> headerMappings = agentProperties.getKnowledgeFilterHeaders();
            if (headerMappings != null) {
                for (Map.Entry<String, String> entry : headerMappings.entrySet()) {
                    if (entry.getKey() == null || entry.getKey().isBlank()) {
                        continue;
                    }
                    applyHeader(filters, entry.getValue(), entry.getKey().trim(), requestHeaders);
                }
            }
        }
        return new KnowledgeCallContext(filters);
    }

    private static void applyGenericFilterHeaders(
            Map<String, String> filters,
            Map<String, String> requestHeaders) {
        for (Map.Entry<String, String> entry : requestHeaders.entrySet()) {
            String headerName = entry.getKey();
            if (headerName == null) {
                continue;
            }
            String lower = headerName.toLowerCase(Locale.ROOT);
            if (!lower.startsWith(GENERIC_FILTER_HEADER_PREFIX)) {
                continue;
            }
            String filterKey = headerName.substring(headerName.length() - lower.length() + GENERIC_FILTER_HEADER_PREFIX.length());
            if (filterKey.isBlank()) {
                continue;
            }
            String value = entry.getValue();
            if (value == null || value.isBlank()) {
                continue;
            }
            filters.put(filterKey.trim(), value.trim());
        }
    }

    private static void applyHeader(
            Map<String, String> filters,
            String headerName,
            String filterKey,
            Map<String, String> requestHeaders) {
        if (headerName == null || headerName.isBlank()) {
            return;
        }
        String value = lookupHeader(requestHeaders, headerName);
        if (value == null || value.isBlank()) {
            return;
        }
        filters.put(filterKey, value.trim());
    }

    private static String lookupHeader(Map<String, String> headers, String headerName) {
        if (headers.containsKey(headerName)) {
            return headers.get(headerName);
        }
        String lower = headerName.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
