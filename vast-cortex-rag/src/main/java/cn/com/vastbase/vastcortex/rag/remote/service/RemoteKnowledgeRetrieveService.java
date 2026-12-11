package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalRequest;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 进程内远程知识检索：管理面试搜与后续 Agent 工具共用。
 * 检索参数由调用方传入，与代码缺省合并；不读连接表。
 */
@Service
public class RemoteKnowledgeRetrieveService {

    private final RemoteKnowledgeConnectionAccess connectionAccess;
    private final RemoteRetrievalConfigSupport retrievalConfigSupport;

    public RemoteKnowledgeRetrieveService(RemoteKnowledgeConnectionAccess connectionAccess,
                                          RemoteRetrievalConfigSupport retrievalConfigSupport) {
        this.connectionAccess = connectionAccess;
        this.retrievalConfigSupport = retrievalConfigSupport;
    }

    /**
     * @param config 可选覆盖；null / 字段 null 走代码缺省；非法值抛 BadRequest
     */
    public List<RemoteHit> retrieve(String connectionId,
                                    List<String> datasetIds,
                                    String query,
                                    RemoteRetrievalConfig config) {
        RemoteKnowledgeConnection connection = connectionAccess.requireEnabled(connectionId);
        RemoteKnowledgeAdapter adapter = connectionAccess.requireAdapter(connection);
        RemoteRetrievalConfig normalized = retrievalConfigSupport.normalizeOrNull(
                connection.getType(), config);
        RemoteRetrievalConfig effective = adapter.effectiveConfig(normalized);

        RemoteRetrievalRequest request = new RemoteRetrievalRequest();
        request.setQuery(query);
        request.setDatasetIds(datasetIds);
        request.setConfig(effective);

        List<RemoteHit> hits = adapter.retrieve(connection, request);
        return truncateHits(hits, effective.getResultMaxChars());
    }

    private static List<RemoteHit> truncateHits(List<RemoteHit> hits, int maxChars) {
        if (hits == null || hits.isEmpty()) {
            return List.of();
        }
        List<RemoteHit> out = new ArrayList<>(hits.size());
        for (RemoteHit hit : hits) {
            if (hit == null) {
                continue;
            }
            String content = hit.getContent();
            if (content != null && content.length() > maxChars) {
                hit.setContent(content.substring(0, maxChars));
            }
            out.add(hit);
        }
        return out;
    }
}
