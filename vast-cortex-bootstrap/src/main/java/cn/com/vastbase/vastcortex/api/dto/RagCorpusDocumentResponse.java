package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentView;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * MANAGED 语料单文件台账响应。
 */
@Schema(description = "MANAGED 语料文件台账")
public class RagCorpusDocumentResponse {

    @Schema(description = "台账行 id")
    private String id;

    @Schema(description = "语料 key")
    private String corpusKey;

    @Schema(description = "相对语料目录路径")
    private String relativePath;

    @Schema(description = "文件大小（字节）")
    private Long fileSize;

    @Schema(description = "内容 SHA-256")
    private String contentHash;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "失败原因")
    private String errorMessage;

    @Schema(description = "解析产物相对路径")
    private String parsedPath;

    @Schema(description = "切块数")
    private Integer chunkCount;

    @Schema(description = "创建人用户 id")
    private String createdBy;

    @Schema(description = "上传时间")
    private String uploadedAt;

    @Schema(description = "解析完成时间")
    private String parsedAt;

    @Schema(description = "入库完成时间")
    private String indexedAt;

    @Schema(description = "更新时间")
    private String updatedAt;

    public static RagCorpusDocumentResponse from(CorpusDocumentView view) {
        RagCorpusDocumentResponse r = new RagCorpusDocumentResponse();
        r.id = view.id();
        r.corpusKey = view.corpusKey();
        r.relativePath = view.relativePath();
        r.fileSize = view.fileSize();
        r.contentHash = view.contentHash();
        r.status = view.status();
        r.errorMessage = view.errorMessage();
        r.parsedPath = view.parsedPath();
        r.chunkCount = view.chunkCount();
        r.createdBy = view.createdBy();
        r.uploadedAt = view.uploadedAt();
        r.parsedAt = view.parsedAt();
        r.indexedAt = view.indexedAt();
        r.updatedAt = view.updatedAt();
        return r;
    }

    public String getId() {
        return id;
    }

    public String getCorpusKey() {
        return corpusKey;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public String getContentHash() {
        return contentHash;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public String getParsedPath() {
        return parsedPath;
    }

    public Integer getChunkCount() {
        return chunkCount;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public String getUploadedAt() {
        return uploadedAt;
    }

    public String getParsedAt() {
        return parsedAt;
    }

    public String getIndexedAt() {
        return indexedAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }
}