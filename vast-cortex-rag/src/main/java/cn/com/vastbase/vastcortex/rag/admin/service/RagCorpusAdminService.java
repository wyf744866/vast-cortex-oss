package cn.com.vastbase.vastcortex.rag.admin.service;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetEntry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentActionResult;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentPage;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

public interface RagCorpusAdminService {

    List<RagCorpusDetailView> listCorpora();

    RagCorpusDetailView getCorpus(CorpusKey key);

    default RagCorpusDetailView createManagedCorpus(
            String key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK) {
        return createManagedCorpus(key, displayName, description, filterKeys, chunkPolicy, topK, null, null);
    }

    /** @param createdBy 平台用户 id；空则回落种子 superadmin id */
    default RagCorpusDetailView createManagedCorpus(
            String key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK,
            String createdBy) {
        return createManagedCorpus(
                key, displayName, description, filterKeys, chunkPolicy, topK, createdBy, null);
    }

    /**
     * @param chunkPresetId 产品分块预设；空则 {@code general}。未知值拒绝。
     */
    RagCorpusDetailView createManagedCorpus(
            String key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            int topK,
            String createdBy,
            String chunkPresetId);

    List<ChunkPresetEntry> listChunkPresets();

    default RagCorpusDetailView patchCorpus(
            CorpusKey key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            Boolean enabled) {
        return patchCorpus(key, displayName, description, filterKeys, chunkPolicy, enabled, null);
    }

    /**
     * @param chunkPresetId 非空时写入 MANAGED 语料；BUNDLED 忽略。不因此重切或改文件状态。
     */
    RagCorpusDetailView patchCorpus(
            CorpusKey key,
            String displayName,
            String description,
            List<String> filterKeys,
            ChunkPolicy chunkPolicy,
            Boolean enabled,
            String chunkPresetId);

    void deleteManagedCorpus(CorpusKey key);

    CorpusImportResult importFile(CorpusKey key, String fileName, InputStream content, long contentLength)
            throws IOException;

    CorpusImportResult importZip(CorpusKey key, InputStream zipStream) throws IOException;

    void requestRebuild(CorpusKey key, boolean force);

    RagSearchResultView search(CorpusKey corpus, String query, Map<String, String> filters, int topK);

    List<String> listParserExtensions();

    CorpusDocumentPage listDocuments(
            CorpusKey key, String status, String keyword, int page, int pageSize);

    CorpusDocumentActionResult parseDocuments(CorpusKey key, List<String> ids);

    CorpusDocumentActionResult parsePending(CorpusKey key);

    CorpusDocumentActionResult indexDocuments(CorpusKey key, List<String> ids);

    CorpusDocumentActionResult indexPending(CorpusKey key);

    CorpusDocumentActionResult reindexAll(CorpusKey key);

    CorpusDocumentActionResult reparse(CorpusKey key, String documentId);

    void deleteDocument(CorpusKey key, String documentId);
}
