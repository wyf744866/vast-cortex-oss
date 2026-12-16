package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetSupport;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * 场景知识库详情响应。
 */
@Schema(description = "场景知识库详情")
public class RagCorpusDetailResponse {

    @Schema(description = "场景库 key")
    private String key;

    @Schema(description = "显示名称")
    private String displayName;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "来源", allowableValues = {"BUNDLED", "MANAGED"})
    private String origin;

    @Schema(description = "语料目录名")
    private String directoryName;

    @Schema(description = "检索过滤维度键名")
    private List<String> filterKeys;

    @Schema(description = "切块策略类型")
    private String chunkPolicyType;

    @Schema(description = "切块策略参数 JSON")
    private String chunkPolicyParams;

    @Schema(description = "MANAGED 分块预设；BUNDLED 为 null",
            allowableValues = {"general", "separator", "qa", "book", "laws", "semantic"})
    private String chunkPresetId;

    @Schema(description = "默认 topK")
    private int topK;

    @Schema(description = "是否启用")
    private boolean enabled;

    @Schema(description = "索引配置已变更、待 rebuild")
    private boolean indexStale;

    @Schema(description = "语料目录下文件数")
    private int documentCount;

    @Schema(description = "向量索引状态")
    private RagCorpusIndexResponse index;

    @Schema(description = "rule 库精确索引错误（仅 rule 可能有值）")
    private String exactIndexError;

    @Schema(description = "MANAGED 文件台账状态统计；BUNDLED 为空")
    private RagCorpusDocumentStatsResponse documentStats;

    public static RagCorpusDetailResponse from(RagCorpusDetailView view) {
        RagCorpusDetailResponse r = new RagCorpusDetailResponse();
        r.key = view.key();
        r.displayName = view.displayName();
        r.description = view.description() == null ? "" : view.description();
        CorpusOrigin origin = view.origin();
        r.origin = origin == null ? "" : origin.name();
        r.directoryName = view.directoryName();
        r.filterKeys = new ArrayList<>(view.filterKeys());
        ChunkPolicy policy = view.chunkPolicy();
        if (policy != null) {
            ChunkPolicyType type = policy.type();
            r.chunkPolicyType = type == null ? "" : type.name();
            r.chunkPolicyParams = policy.paramsJson() == null ? "" : policy.paramsJson();
            r.chunkPresetId = ChunkPresetSupport.detailWire(origin, policy.paramsJson());
        } else {
            r.chunkPresetId = ChunkPresetSupport.detailWire(origin, null);
        }
        r.topK = view.topK();
        r.enabled = view.enabled();
        r.indexStale = view.indexStale();
        r.documentCount = view.documentCount();
        if (view.index() != null) {
            r.index = RagCorpusIndexResponse.from(view.index());
        }
        r.exactIndexError = view.exactIndexError() == null ? "" : view.exactIndexError();
        r.documentStats = RagCorpusDocumentStatsResponse.from(view.documentStats());
        return r;
    }

    public String getKey() {
        return key;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDescription() {
        return description;
    }

    public String getOrigin() {
        return origin;
    }

    public String getDirectoryName() {
        return directoryName;
    }

    public List<String> getFilterKeys() {
        return filterKeys;
    }

    public String getChunkPolicyType() {
        return chunkPolicyType;
    }

    public String getChunkPolicyParams() {
        return chunkPolicyParams;
    }

    public String getChunkPresetId() {
        return chunkPresetId;
    }

    public int getTopK() {
        return topK;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean isIndexStale() {
        return indexStale;
    }

    public int getDocumentCount() {
        return documentCount;
    }

    public RagCorpusIndexResponse getIndex() {
        return index;
    }

    public String getExactIndexError() {
        return exactIndexError;
    }

    public RagCorpusDocumentStatsResponse getDocumentStats() {
        return documentStats;
    }
}
