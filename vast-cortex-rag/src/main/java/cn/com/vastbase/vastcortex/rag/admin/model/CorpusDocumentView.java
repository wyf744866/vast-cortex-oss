package cn.com.vastbase.vastcortex.rag.admin.model;

/**
 * MANAGED 文件台账管理面视图。
 */
public record CorpusDocumentView(
        String id,
        String corpusKey,
        String relativePath,
        Long fileSize,
        String contentHash,
        String status,
        String errorMessage,
        String parsedPath,
        Integer chunkCount,
        String createdBy,
        String uploadedAt,
        String parsedAt,
        String indexedAt,
        String updatedAt) {
}
