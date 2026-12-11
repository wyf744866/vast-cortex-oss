package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "远程知识管理面检索验证响应")
public class RemoteKnowledgeSearchResponse {

    @Schema(description = "命中列表")
    private List<RemoteHit> hits = new ArrayList<>();

    @Schema(description = "检索成功但无命中时为 true")
    private boolean empty;

    public static RemoteKnowledgeSearchResponse of(List<RemoteHit> hits) {
        RemoteKnowledgeSearchResponse response = new RemoteKnowledgeSearchResponse();
        if (hits == null || hits.isEmpty()) {
            response.hits = List.of();
            response.empty = true;
            return response;
        }
        response.hits = hits;
        response.empty = false;
        return response;
    }

    public List<RemoteHit> getHits() {
        return hits;
    }

    public boolean isEmpty() {
        return empty;
    }
}
