package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentStats;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.store.VectorStoreFactory;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * MANAGED 文件台账：对账、登记、覆盖撤销、启动恢复。
 */
@Service
public class CorpusDocumentLedgerService {

    private static final Logger log = LoggerFactory.getLogger(CorpusDocumentLedgerService.class);

    private final CorpusDocumentMapper documentMapper;
    private final CorpusFileStore fileStore;
    private final VectorStoreJdbcHelper jdbcHelper;

    public CorpusDocumentLedgerService(
            CorpusDocumentMapper documentMapper,
            CorpusFileStore fileStore,
            VectorStoreJdbcHelper jdbcHelper) {
        this.documentMapper = documentMapper;
        this.fileStore = fileStore;
        this.jdbcHelper = jdbcHelper;
    }

    public Optional<CorpusDocumentRecord> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(documentMapper.selectById(id));
    }

    public List<CorpusDocumentRecord> listByIds(CorpusKey corpusKey, Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return documentMapper.selectList(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value())
                .in(CorpusDocumentRecord::getId, ids));
    }

    public Optional<CorpusDocumentRecord> findByPath(CorpusKey corpusKey, String relativePath) {
        return Optional.ofNullable(documentMapper.selectOne(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value())
                .eq(CorpusDocumentRecord::getRelativePath, relativePath)));
    }

    public List<CorpusDocumentRecord> listByCorpus(CorpusKey corpusKey) {
        return documentMapper.selectList(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value())
                .orderByAsc(CorpusDocumentRecord::getRelativePath));
    }

    public List<CorpusDocumentRecord> listByStatus(CorpusKey corpusKey, CorpusDocumentStatus status) {
        return documentMapper.selectList(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value())
                .eq(CorpusDocumentRecord::getStatus, status.name())
                .orderByAsc(CorpusDocumentRecord::getId));
    }

    public CorpusDocumentStats stats(CorpusKey corpusKey) {
        List<Map<String, Object>> rows = documentMapper.countByStatus(corpusKey.value());
        Map<String, Integer> byStatus = new HashMap<>();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                Object status = mapValue(row, "status");
                Object cnt = mapValue(row, "cnt");
                if (status == null) {
                    continue;
                }
                int c = cnt instanceof Number n ? n.intValue() : 0;
                byStatus.put(String.valueOf(status), c);
            }
        }
        return CorpusDocumentStats.of(byStatus);
    }

    public int countDocuments(CorpusKey corpusKey) {
        Long count = documentMapper.selectCount(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value()));
        return count == null ? 0 : count.intValue();
    }

    /**
     * 磁盘 ↔ 台账对账。{@code onlyPaths} 非空时仅处理这些相对路径（导入后增量）。
     */
    public void reconcile(CorpusDefinition definition, Path corpusDir, Collection<String> onlyPaths)
            throws IOException {
        ChunkPolicyType policy = definition.chunkPolicy().type();
        List<CorpusFileRef> diskFiles = fileStore.scan(corpusDir, policy);
        Map<String, CorpusFileRef> diskByPath = new HashMap<>();
        for (CorpusFileRef ref : diskFiles) {
            diskByPath.put(ref.relativePath(), ref);
        }

        Set<String> scope = onlyPaths == null || onlyPaths.isEmpty()
                ? null
                : new HashSet<>(onlyPaths);

        List<CorpusDocumentRecord> ledgerRows = listByCorpus(definition.key());
        Map<String, CorpusDocumentRecord> ledgerByPath = new HashMap<>();
        for (CorpusDocumentRecord row : ledgerRows) {
            ledgerByPath.put(row.getRelativePath(), row);
        }

        for (Map.Entry<String, CorpusFileRef> e : diskByPath.entrySet()) {
            if (scope != null && !scope.contains(e.getKey())) {
                continue;
            }
            CorpusDocumentRecord existing = ledgerByPath.get(e.getKey());
            if (existing == null) {
                registerUploaded(definition.key(), e.getValue(), null);
                continue;
            }
            if (isProcessing(existing.getStatus())) {
                continue;
            }
            String hash = sha256(e.getValue().absolutePath());
            if (!Objects.equals(hash, existing.getContentHash())) {
                revokeDownstreamToUploaded(definition.key(), corpusDir, existing, e.getValue(), hash);
            }
        }

        for (CorpusDocumentRecord row : ledgerRows) {
            if (scope != null && !scope.contains(row.getRelativePath())) {
                continue;
            }
            if (diskByPath.containsKey(row.getRelativePath())) {
                continue;
            }
            removeLedgerAndArtifacts(definition.key(), row, corpusDir);
        }
    }

    public CorpusDocumentRecord registerOrRefreshAfterImport(
            CorpusKey corpusKey,
            Path corpusDir,
            String relativePath,
            String createdBy) throws IOException {
        Path absolute = corpusDir.resolve(relativePath).normalize();
        if (!Files.isRegularFile(absolute)) {
            throw new IOException("imported file missing: " + relativePath);
        }
        Optional<CorpusDocumentRecord> existing = findByPath(corpusKey, relativePath);
        String hash = sha256(absolute);
        long size = Files.size(absolute);
        Instant now = Instant.now();
        if (existing.isEmpty()) {
            CorpusFileRef ref = new CorpusFileRef(relativePath, absolute);
            return registerUploaded(corpusKey, ref, createdBy);
        }
        CorpusDocumentRecord row = existing.get();
        if (isProcessing(row.getStatus())) {
            return row;
        }
        revokeDownstreamToUploaded(
                corpusKey, corpusDir, row, new CorpusFileRef(relativePath, absolute), hash);
        CorpusDocumentRecord refreshed = documentMapper.selectById(row.getId());
        if (createdBy != null && !createdBy.isBlank() && refreshed != null) {
            refreshed.setCreatedBy(createdBy);
            refreshed.setUploadedAt(now);
            refreshed.setUpdatedAt(now);
            documentMapper.updateById(refreshed);
            return documentMapper.selectById(refreshed.getId());
        }
        return refreshed;
    }

    /**
     * 启动恢复：PARSING→UPLOADED；INDEXING→PARSED 并清理未完成代次向量。不自动续跑。
     */
    public void recoverInterrupted(CorpusKey corpusKey) {
        Instant now = Instant.now();
        List<CorpusDocumentRecord> parsing = listByStatus(corpusKey, CorpusDocumentStatus.PARSING);
        for (CorpusDocumentRecord row : parsing) {
            row.setStatus(CorpusDocumentStatus.UPLOADED.name());
            row.setUpdatedAt(now);
            documentMapper.updateById(row);
            log.info("[{}] recovered PARSING -> UPLOADED for document id={}", corpusKey, row.getId());
        }
        List<CorpusDocumentRecord> indexing = listByStatus(corpusKey, CorpusDocumentStatus.INDEXING);
        String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + corpusKey.vectorTableName();
        for (CorpusDocumentRecord row : indexing) {
            String building = row.getBuildingGeneration();
            if (building != null && !building.isBlank()) {
                try {
                    jdbcHelper.deleteFileGeneration(
                            fqn, CorpusDocumentConstants.fileIdOf(row.getId()), building);
                } catch (RuntimeException e) {
                    log.warn("[{}] failed to clean building generation for id={}: {}",
                            corpusKey, row.getId(), e.getMessage());
                }
            }
            row.setBuildingGeneration(null);
            row.setStatus(CorpusDocumentStatus.PARSED.name());
            row.setUpdatedAt(now);
            documentMapper.updateById(row);
            log.info("[{}] recovered INDEXING -> PARSED for document id={}", corpusKey, row.getId());
        }
    }

    /**
     * 条件抢占状态。成功返回 true。
     */
    public boolean claimStatus(Long id, Collection<CorpusDocumentStatus> from, CorpusDocumentStatus to) {
        List<String> fromNames = from.stream().map(Enum::name).toList();
        return documentMapper.claimStatus(id, fromNames, to.name(), Instant.now()) > 0;
    }

    public void update(CorpusDocumentRecord row) {
        row.setUpdatedAt(Instant.now());
        documentMapper.updateById(row);
    }

    @Transactional
    public void deleteRow(CorpusDocumentRecord row) {
        documentMapper.deleteById(row.getId());
    }

    public void deleteAllForCorpus(CorpusKey corpusKey) {
        documentMapper.delete(new LambdaQueryWrapper<CorpusDocumentRecord>()
                .eq(CorpusDocumentRecord::getCorpusKey, corpusKey.value()));
    }

    public void deleteParsedArtifact(Path corpusDir, CorpusDocumentRecord row) {
        if (row.getParsedPath() == null || row.getParsedPath().isBlank()) {
            return;
        }
        Path parsed = corpusDir.resolve(row.getParsedPath()).normalize();
        try {
            Files.deleteIfExists(parsed);
        } catch (IOException e) {
            log.warn("failed to delete parsed artifact {}: {}", parsed, e.getMessage());
        }
    }

    public void deleteVectorsForFile(CorpusKey corpusKey, Long documentId) {
        String fqn = VectorStoreFactory.VECTOR_SCHEMA + "." + corpusKey.vectorTableName();
        try {
            jdbcHelper.deleteByFile(fqn, CorpusDocumentConstants.fileIdOf(documentId));
        } catch (RuntimeException e) {
            log.warn("[{}] failed to delete vectors for file_id={}: {}",
                    corpusKey, documentId, e.getMessage());
        }
    }

    public static boolean isProcessing(String status) {
        return CorpusDocumentStatus.PARSING.name().equals(status)
                || CorpusDocumentStatus.INDEXING.name().equals(status);
    }

    /** H2 等驱动可能返回大写列名；按大小写不敏感取 Map 值。 */
    private static Object mapValue(Map<String, Object> row, String key) {
        if (row.containsKey(key)) {
            return row.get(key);
        }
        for (Map.Entry<String, Object> e : row.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(key)) {
                return e.getValue();
            }
        }
        return null;
    }

    public static String sha256(Path file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest()).toLowerCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private CorpusDocumentRecord registerUploaded(
            CorpusKey corpusKey, CorpusFileRef ref, String createdBy) throws IOException {
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey.value());
        row.setRelativePath(ref.relativePath());
        row.setFileSize(Files.size(ref.absolutePath()));
        row.setContentHash(sha256(ref.absolutePath()));
        row.setStatus(CorpusDocumentStatus.UPLOADED.name());
        row.setCreatedBy(createdBy);
        row.setUploadedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        documentMapper.insert(row);
        return row;
    }

    private void revokeDownstreamToUploaded(
            CorpusKey corpusKey,
            Path corpusDir,
            CorpusDocumentRecord row,
            CorpusFileRef ref,
            String newHash) throws IOException {
        deleteVectorsForFile(corpusKey, row.getId());
        deleteParsedArtifact(corpusDir, row);
        Instant now = Instant.now();
        row.setContentHash(newHash);
        row.setFileSize(Files.size(ref.absolutePath()));
        row.setStatus(CorpusDocumentStatus.UPLOADED.name());
        row.setErrorMessage(null);
        row.setParsedPath(null);
        row.setChunkCount(null);
        row.setActiveGeneration(null);
        row.setBuildingGeneration(null);
        row.setParsedAt(null);
        row.setIndexedAt(null);
        row.setUploadedAt(now);
        row.setUpdatedAt(now);
        documentMapper.updateById(row);
    }

    private void removeLedgerAndArtifacts(
            CorpusKey corpusKey, CorpusDocumentRecord row, Path corpusDir) {
        deleteParsedArtifact(corpusDir, row);
        deleteVectorsForFile(corpusKey, row.getId());
        documentMapper.deleteById(row.getId());
        log.info("[{}] removed orphan ledger row id={} path={}",
                corpusKey, row.getId(), row.getRelativePath());
    }
}
