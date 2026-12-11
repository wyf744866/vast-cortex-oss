package cn.com.vastbase.vastcortex.rag.vector.entity;

import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 向量索引元数据行（rag_index_meta，id 为 {@code CorpusKey#metaKey()}）。
 * 内存快照 {@link VectorIndexSnapshot} 与表行分离，转换在 VectorIndexMetaService（设计 D4）。
 */
@TableName("rag_index_meta")
public class RagIndexMeta {

    @TableId(type = IdType.INPUT)
    private String id;

    /** VectorIndexStatus.name()。 */
    private String status;

    private String corpusHash;

    private String embedModelId;

    private Integer embedDimensions;

    private String message;

    private Instant updatedAt;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCorpusHash() {
        return corpusHash;
    }

    public void setCorpusHash(String corpusHash) {
        this.corpusHash = corpusHash;
    }

    public String getEmbedModelId() {
        return embedModelId;
    }

    public void setEmbedModelId(String embedModelId) {
        this.embedModelId = embedModelId;
    }

    public Integer getEmbedDimensions() {
        return embedDimensions;
    }

    public void setEmbedDimensions(Integer embedDimensions) {
        this.embedDimensions = embedDimensions;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
