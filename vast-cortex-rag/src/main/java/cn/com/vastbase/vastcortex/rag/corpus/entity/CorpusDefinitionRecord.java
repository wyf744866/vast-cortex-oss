package cn.com.vastbase.vastcortex.rag.corpus.entity;

import cn.com.vastbase.vastcortex.common.typehandler.JsonbStringTypeHandler;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * 语料定义表行（rag_corpus_definition）。领域对象 {@link CorpusDefinition}（值对象风格）保持不动，
 * 二者经 CorpusDefinitionService 互相转换（设计 D4「领域/表行分离」）。
 * {@code filter_keys_json} 为 TEXT 列存 JSON 字符串，解析容错在转换层。
 */
@TableName("rag_corpus_definition")
public class CorpusDefinitionRecord {

    @TableId(type = IdType.INPUT)
    private String corpusKey;

    private String displayName;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String description;

    /** CorpusOrigin.name()。 */
    private String origin;

    private String directoryName;

    /** JSON 数组文本（列本身 TEXT）。 */
    private String filterKeysJson;

    /** ChunkPolicyType 持久化值。 */
    private String chunkPolicyType;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String chunkPolicyParams;

    private Integer topK;

    private Integer documentCount;

    private boolean enabled;

    private boolean indexStale;

    private Instant updatedAt;

    private String createdBy;

    @TableField(typeHandler = JsonbStringTypeHandler.class)
    private String shareConfig;

    public String getCorpusKey() {
        return corpusKey;
    }

    public void setCorpusKey(String corpusKey) {
        this.corpusKey = corpusKey;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getOrigin() {
        return origin;
    }

    public void setOrigin(String origin) {
        this.origin = origin;
    }

    public String getDirectoryName() {
        return directoryName;
    }

    public void setDirectoryName(String directoryName) {
        this.directoryName = directoryName;
    }

    public String getFilterKeysJson() {
        return filterKeysJson;
    }

    public void setFilterKeysJson(String filterKeysJson) {
        this.filterKeysJson = filterKeysJson;
    }

    public String getChunkPolicyType() {
        return chunkPolicyType;
    }

    public void setChunkPolicyType(String chunkPolicyType) {
        this.chunkPolicyType = chunkPolicyType;
    }

    public String getChunkPolicyParams() {
        return chunkPolicyParams;
    }

    public void setChunkPolicyParams(String chunkPolicyParams) {
        this.chunkPolicyParams = chunkPolicyParams;
    }

    public Integer getTopK() {
        return topK;
    }

    public void setTopK(Integer topK) {
        this.topK = topK;
    }

    public Integer getDocumentCount() {
        return documentCount;
    }

    public void setDocumentCount(Integer documentCount) {
        this.documentCount = documentCount;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isIndexStale() {
        return indexStale;
    }

    public void setIndexStale(boolean indexStale) {
        this.indexStale = indexStale;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public String getShareConfig() {
        return shareConfig;
    }

    public void setShareConfig(String shareConfig) {
        this.shareConfig = shareConfig;
    }
}
