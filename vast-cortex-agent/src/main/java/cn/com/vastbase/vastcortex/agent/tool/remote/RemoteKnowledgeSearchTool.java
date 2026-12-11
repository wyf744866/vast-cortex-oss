package cn.com.vastbase.vastcortex.agent.tool.remote;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.agent.tool.AgentToolSupport;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 编排会话通用远程知识检索工具。数据集范围与检索参数来自快照 {@link AgentKnowledgeScope}。
 */
public final class RemoteKnowledgeSearchTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeSearchTool.class);

    private static final String QUERY_PARAM = "query";
    private static final String DATASET_PARAM = "dataset";

    private final RemoteKnowledgeRetrieveService retrieveService;
    private final RemoteKnowledgeService remoteKnowledgeService;

    public RemoteKnowledgeSearchTool(
            RemoteKnowledgeRetrieveService retrieveService,
            RemoteKnowledgeService remoteKnowledgeService) {
        this.retrieveService = retrieveService;
        this.remoteKnowledgeService = remoteKnowledgeService;
    }

    @Override
    public String getName() {
        return AgentKnowledgeConstants.SEARCH_REMOTE_KNOWLEDGE_TOOL;
    }

    @Override
    public String getDescription() {
        return "Search one remote knowledge dataset bound to this agent. "
                + "dataset is required (snapshot dataset id or display name).";
    }

    @Override
    public Map<String, Object> getParameters() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(QUERY_PARAM, AgentToolSupport.stringParam("Keyword or question to search."));
        properties.put(
                DATASET_PARAM,
                AgentToolSupport.stringParam(
                        "Required dataset id or display name from the session knowledge list."));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        schema.put("required", List.of(QUERY_PARAM, DATASET_PARAM));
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
        AgentKnowledgeScope scope = resolveScope(param);
        if (scope == null || !scope.hasRemote()) {
            return AgentToolSupport.textResult("remote knowledge is not available in this session");
        }
        String query = extract(param, QUERY_PARAM);
        if (query.isBlank()) {
            return AgentToolSupport.textResult("query is required");
        }
        String datasetFilter = extract(param, DATASET_PARAM);
        if (datasetFilter.isBlank()) {
            return AgentToolSupport.textResult("dataset is required");
        }
        List<RemoteKnowledgeBinding> targets = resolveTargets(scope.remoteBindings(), datasetFilter);
        if (targets.isEmpty()) {
            return AgentToolSupport.textResult(
                    "dataset not in session knowledge scope: " + datasetFilter);
        }
        StringBuilder out = new StringBuilder();
        int successConnections = 0;
        int failedConnections = 0;
        for (RemoteKnowledgeBinding binding : targets) {
            String section = retrieveOne(binding, query, datasetFilter);
            if (section.startsWith("[连接：") && section.contains("不可用：")) {
                failedConnections += 1;
            } else {
                successConnections += 1;
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(section);
            if (out.length() >= AgentKnowledgeConstants.REMOTE_SEARCH_OUTPUT_MAX_CHARS) {
                break;
            }
        }
        if (successConnections == 0 && failedConnections > 0) {
            return AgentToolSupport.textResult(
                    truncate("知识库不可用：全部远程连接均失败。\n" + out));
        }
        return AgentToolSupport.textResult(truncate(out.toString()));
    }

    private String retrieveOne(RemoteKnowledgeBinding binding, String query, String datasetFilter) {
        String connectionLabel = connectionLabel(binding.connectionId());
        List<String> datasetIds = new ArrayList<>();
        Map<String, String> idToName = new LinkedHashMap<>();
        for (RemoteDatasetRef dataset : binding.datasets()) {
            if (datasetFilter.equals(dataset.id()) || datasetFilter.equals(dataset.name())) {
                datasetIds.add(dataset.id());
                idToName.put(dataset.id(), dataset.name());
            }
        }
        if (datasetIds.isEmpty()) {
            return "[连接：" + connectionLabel + "] 不可用：no matching dataset in binding";
        }
        try {
            List<RemoteHit> hits = retrieveService.retrieve(
                    binding.connectionId(),
                    datasetIds,
                    query,
                    binding.retrievalConfig());
            return formatHits(connectionLabel, hits, idToName);
        } catch (RemoteKnowledgeUnavailableException e) {
            log.warn(
                    "remote knowledge retrieve failed connection={} reason={}",
                    binding.connectionId(),
                    e.getMessage());
            return "[连接：" + connectionLabel + "] 不可用：" + e.getMessage();
        } catch (RuntimeException e) {
            log.warn(
                    "remote knowledge retrieve failed connection={}: {}",
                    binding.connectionId(),
                    e.getMessage());
            return "[连接：" + connectionLabel + "] 不可用：" + e.getMessage();
        }
    }

    private static String formatHits(
            String connectionLabel, List<RemoteHit> hits, Map<String, String> idToName) {
        StringBuilder section = new StringBuilder();
        section.append("[连接：").append(connectionLabel).append("]\n");
        if (hits == null || hits.isEmpty()) {
            section.append("无命中");
            return section.toString();
        }
        int index = 1;
        for (RemoteHit hit : hits) {
            if (hit == null) {
                continue;
            }
            String doc = hit.getDocumentName() == null || hit.getDocumentName().isBlank()
                    ? "(unnamed)"
                    : hit.getDocumentName();
            String datasetName = idToName.getOrDefault(
                    hit.getDatasetId() == null ? "" : hit.getDatasetId(),
                    hit.getDatasetId() == null ? "?" : hit.getDatasetId());
            String score = hit.getScore() == null ? "?" : String.format("%.2f", hit.getScore());
            section.append(index)
                    .append(". 《")
                    .append(doc)
                    .append("》(")
                    .append(datasetName)
                    .append(", score=")
                    .append(score)
                    .append(")\n");
            if (hit.getContent() != null && !hit.getContent().isBlank()) {
                section.append("   ").append(hit.getContent().replace("\n", "\n   ")).append('\n');
            }
            index += 1;
        }
        return section.toString().stripTrailing();
    }

    private static List<RemoteKnowledgeBinding> resolveTargets(
            List<RemoteKnowledgeBinding> bindings, String datasetFilter) {
        List<RemoteKnowledgeBinding> matched = new ArrayList<>();
        for (RemoteKnowledgeBinding binding : bindings) {
            for (RemoteDatasetRef dataset : binding.datasets()) {
                if (datasetFilter.equals(dataset.id()) || datasetFilter.equals(dataset.name())) {
                    matched.add(binding);
                    break;
                }
            }
        }
        return matched;
    }

    private String connectionLabel(String connectionId) {
        try {
            RemoteKnowledgeConnection connection = remoteKnowledgeService.get(connectionId);
            if (connection.getName() != null && !connection.getName().isBlank()) {
                return connection.getName();
            }
        } catch (RuntimeException ignored) {
            // 连接可能已删；仍用 id 标注
        }
        return connectionId;
    }

    private static AgentKnowledgeScope resolveScope(ToolCallParam param) {
        if (param == null || param.getRuntimeContext() == null) {
            return null;
        }
        RuntimeContext ctx = param.getRuntimeContext();
        return ctx.get(AgentKnowledgeScope.class);
    }

    private static String extract(ToolCallParam param, String key) {
        if (param == null || param.getInput() == null) {
            return "";
        }
        return AgentToolSupport.stringValue(param.getInput().get(key));
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= AgentKnowledgeConstants.REMOTE_SEARCH_OUTPUT_MAX_CHARS) {
            return text;
        }
        return text.substring(0, AgentKnowledgeConstants.REMOTE_SEARCH_OUTPUT_MAX_CHARS)
                + "\n…(truncated)";
    }
}
