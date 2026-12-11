package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 单语料向量索引状态（{@code corpora.<metaKey>}）。
 */
@Schema(description = "单语料 RAG 向量索引状态")
public class RagCorpusIndexResponse {

    @Schema(description = "语料索引状态", allowableValues = {"EMPTY", "BUILDING", "READY", "DEGRADED", "FAILED"})
    private String status;

    @Schema(description = "语料指纹摘要（截断）")
    private String corpusHashSummary;

    @Schema(description = "构建所用 embedding 模型 ID")
    private String embedModelId;

    @Schema(description = "构建所用 embedding 模型名称")
    private String embedModelName;

    @Schema(description = "embedding 维度")
    private Integer embedDimensions;

    @Schema(description = "状态说明")
    private String message;

    @Schema(description = "状态更新时间（epoch ms）")
    private long updatedAtEpochMs;

    public static RagCorpusIndexResponse from(VectorIndexSnapshot snap) {
        RagCorpusIndexResponse r = new RagCorpusIndexResponse();
        VectorIndexStatus status = snap.status();
        r.status = status == null ? VectorIndexStatus.EMPTY.name() : status.name();
        r.corpusHashSummary = snap.corpusHashSummary();
        r.embedModelId = snap.embedModelId() == null ? "" : snap.embedModelId();
        r.embedModelName = snap.embedModelName() == null ? "" : snap.embedModelName();
        r.embedDimensions = snap.embedDimensions();
        r.message = snap.message() == null ? "" : snap.message();
        r.updatedAtEpochMs = snap.updatedAtEpochMs();
        return r;
    }

    public String getStatus() {
        return status;
    }

    public String getCorpusHashSummary() {
        return corpusHashSummary;
    }

    public String getEmbedModelId() {
        return embedModelId;
    }

    public String getEmbedModelName() {
        return embedModelName;
    }

    public Integer getEmbedDimensions() {
        return embedDimensions;
    }

    public String getMessage() {
        return message;
    }

    public long getUpdatedAtEpochMs() {
        return updatedAtEpochMs;
    }
}
