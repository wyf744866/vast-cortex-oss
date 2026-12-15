package cn.com.vastbase.vastcortex.rag.corpus.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.Instant;

/**
 * MANAGED 语料文件台账行（rag_corpus_document）。
 */
@TableName("rag_corpus_document")
public class CorpusDocumentRecord {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String corpusKey;

    private String relativePath;

    private Long fileSize;

    private String contentHash;

    /** {@link cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus#name()}。 */
    private String status;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String errorMessage;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String parsedPath;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer chunkCount;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String activeGeneration;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String buildingGeneration;

    private String createdBy;

    private Instant uploadedAt;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Instant parsedAt;

    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Instant indexedAt;

    private Instant createdAt;

    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getCorpusKey() {
        return corpusKey;
    }

    public void setCorpusKey(String corpusKey) {
        this.corpusKey = corpusKey;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public void setFileSize(Long fileSize) {
        this.fileSize = fileSize;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getParsedPath() {
        return parsedPath;
    }

    public void setParsedPath(String parsedPath) {
        this.parsedPath = parsedPath;
    }

    public Integer getChunkCount() {
        return chunkCount;
    }

    public void setChunkCount(Integer chunkCount) {
        this.chunkCount = chunkCount;
    }

    public String getActiveGeneration() {
        return activeGeneration;
    }

    public void setActiveGeneration(String activeGeneration) {
        this.activeGeneration = activeGeneration;
    }

    public String getBuildingGeneration() {
        return buildingGeneration;
    }

    public void setBuildingGeneration(String buildingGeneration) {
        this.buildingGeneration = buildingGeneration;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getUploadedAt() {
        return uploadedAt;
    }

    public void setUploadedAt(Instant uploadedAt) {
        this.uploadedAt = uploadedAt;
    }

    public Instant getParsedAt() {
        return parsedAt;
    }

    public void setParsedAt(Instant parsedAt) {
        this.parsedAt = parsedAt;
    }

    public Instant getIndexedAt() {
        return indexedAt;
    }

    public void setIndexedAt(Instant indexedAt) {
        this.indexedAt = indexedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
