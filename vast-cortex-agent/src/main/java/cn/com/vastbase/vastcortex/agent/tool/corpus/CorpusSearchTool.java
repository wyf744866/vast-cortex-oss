package cn.com.vastbase.vastcortex.agent.tool.corpus;

import cn.com.vastbase.vastcortex.agent.context.KnowledgeCallContext;
import cn.com.vastbase.vastcortex.agent.tool.AgentToolSupport;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHit;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 单语料库只读向量检索工具（AgentScope {@link AgentTool}）。执行时从 {@link CorpusRegistry} 现查定义。
 */
public final class CorpusSearchTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(CorpusSearchTool.class);

    private static final String QUERY_PARAM = "query";
    private static final String MISS_HINT_SUFFIX = " 未命中，请使用自身知识判断。";

    private final String toolName;
    private final CorpusKey corpusKey;
    private final CorpusRegistry corpusRegistry;
    private final KnowledgeRetrieve knowledgeRetrieve;

    public CorpusSearchTool(
            String toolName,
            CorpusKey corpusKey,
            CorpusRegistry corpusRegistry,
            KnowledgeRetrieve knowledgeRetrieve) {
        if (toolName == null || toolName.isBlank()) {
            throw new IllegalArgumentException("tool name is required");
        }
        if (corpusKey == null) {
            throw new IllegalArgumentException("corpus key is required");
        }
        this.toolName = toolName;
        this.corpusKey = corpusKey;
        this.corpusRegistry = corpusRegistry;
        this.knowledgeRetrieve = knowledgeRetrieve;
    }

    @Override
    public String getName() {
        return toolName;
    }

    /** 本工具绑定的语料库 key。 */
    public CorpusKey corpusKey() {
        return corpusKey;
    }

    @Override
    public String getDescription() {
        Optional<CorpusDefinition> definition = corpusRegistry.find(corpusKey);
        if (definition.isEmpty()) {
            return fallbackDescription();
        }
        CorpusDefinition def = definition.get();
        String desc = def.description();
        if (desc == null || desc.isBlank()) {
            desc = fallbackDescription();
        }
        List<String> filterKeys = def.filterKeys();
        if (filterKeys.isEmpty()) {
            return desc;
        }
        // filterKeys 暴露为可选工具参数；具体取值约定写在语料 description。
        return desc + " Optional filter args: " + String.join(", ", filterKeys)
                + " (missing filters may yield empty results).";
    }

    @Override
    public Map<String, Object> getParameters() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(
                QUERY_PARAM,
                stringProperty("Keyword or phrase to search in corpus " + corpusKey.value()));
        for (String filterKey : resolvedFilterKeys()) {
            if (isFilterParam(filterKey)) {
                properties.put(filterKey, stringProperty("Optional filter " + filterKey));
            }
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.of(QUERY_PARAM));
        return schema;
    }

    @Override
    public boolean isReadOnly() {
        return true;
    }

    @Override
    public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return Mono.fromCallable(() -> execute(param));
    }

    private ToolResultBlock execute(ToolCallParam param) {
        String query = extractStringInput(param, QUERY_PARAM);
        if (query.isBlank()) {
            return AgentToolSupport.textResult("[" + corpusKey.value() + "] query is required");
        }
        Optional<CorpusDefinition> definition = corpusRegistry.find(corpusKey);
        if (definition.isEmpty() || !definition.get().enabled()) {
            return AgentToolSupport.textResult("[" + query + "]" + MISS_HINT_SUFFIX);
        }
        Map<String, String> filters = mergeFilters(
                definition.get().filterKeys(), resolveCallContext(param), param);
        RetrievalHit hit;
        try {
            hit = knowledgeRetrieve.search(new KnowledgeQuery(corpusKey, query, filters));
        } catch (RuntimeException e) {
            log.warn("[{}] knowledge search failed for query='{}': {}", corpusKey, query, e.getMessage());
            return AgentToolSupport.textResult("[" + query + "]" + MISS_HINT_SUFFIX);
        }
        if (hit == null || !hit.isHit()) {
            return AgentToolSupport.textResult("[" + query + "]" + MISS_HINT_SUFFIX);
        }
        String body = "[" + query + "] 命中 " + hit.hitCount() + " 条:\n" + hit.content();
        if (body.length() > CorpusToolConstants.KNOWLEDGE_TOOL_RESULT_MAX_CHARS) {
            body = body.substring(0, CorpusToolConstants.KNOWLEDGE_TOOL_RESULT_MAX_CHARS);
        }
        return AgentToolSupport.textResult(body);
    }

    /**
     * 运行时上下文作缺省，工具入参非空时覆盖同名 filter。
     */
    private static Map<String, String> mergeFilters(
            List<String> filterKeys,
            KnowledgeCallContext callContext,
            ToolCallParam param) {
        Map<String, String> merged = new LinkedHashMap<>(callContext.filtersForCorpus(filterKeys));
        if (filterKeys == null) {
            return Map.copyOf(merged);
        }
        for (String key : filterKeys) {
            if (isFilterParam(key)) {
                String fromTool = extractStringInput(param, key);
                if (!fromTool.isBlank()) {
                    merged.put(key, fromTool);
                }
            }
        }
        return Map.copyOf(merged);
    }

    private List<String> resolvedFilterKeys() {
        return corpusRegistry.find(corpusKey)
                .map(CorpusDefinition::filterKeys)
                .orElse(List.of());
    }

    private String fallbackDescription() {
        return "Search knowledge corpus " + corpusKey.value();
    }

    private static boolean isFilterParam(String key) {
        return key != null && !key.isBlank() && !QUERY_PARAM.equals(key);
    }

    private static Map<String, Object> stringProperty(String description) {
        return AgentToolSupport.stringParam(description);
    }

    private KnowledgeCallContext resolveCallContext(ToolCallParam param) {
        if (param == null || param.getRuntimeContext() == null) {
            return new KnowledgeCallContext(Map.of());
        }
        Object value = param.getRuntimeContext().get(KnowledgeCallContext.class);
        if (value instanceof KnowledgeCallContext ctx) {
            return ctx;
        }
        return new KnowledgeCallContext(Map.of());
    }

    private static String extractStringInput(ToolCallParam param, String key) {
        if (param == null || param.getInput() == null || key == null) {
            return "";
        }
        Object raw = param.getInput().get(key);
        return AgentToolSupport.stringValue(raw);
    }

}
