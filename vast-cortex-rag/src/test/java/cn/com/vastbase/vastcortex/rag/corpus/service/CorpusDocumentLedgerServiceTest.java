package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.corpus.CorpusDocumentH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 台账对账、覆盖导入撤销、启动恢复。
 */
class CorpusDocumentLedgerServiceTest {

    @TempDir
    Path tempDir;

    private CorpusKey corpusKey;
    private Path corpusDir;
    private CorpusDefinition definition;
    private CorpusDocumentMapper mapper;
    private VectorStoreJdbcHelper jdbcHelper;
    private CorpusDocumentLedgerService ledger;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);
        definition = CorpusDocumentH2Support.managedDefinition(corpusKey, "demo_kb");

        DataSource ds = CorpusDocumentH2Support.dataSource("ledger");
        mapper = CorpusDocumentH2Support.mapper(ds);
        jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.deleteByFile(anyString(), anyString())).thenReturn(0);
        when(jdbcHelper.deleteFileGeneration(anyString(), anyString(), anyString())).thenReturn(0);
        ledger = new CorpusDocumentLedgerService(mapper, new CorpusFileStore(), jdbcHelper);
    }

    @Test
    void reconcileRegistersDiskFileMissingFromLedger() throws Exception {
        Files.writeString(corpusDir.resolve("new.md"), "# hello");
        ledger.reconcile(definition, corpusDir, null);

        CorpusDocumentRecord row = ledger.findByPath(corpusKey, "new.md").orElseThrow();
        assertEquals(CorpusDocumentStatus.UPLOADED.name(), row.getStatus());
        assertEquals(64, row.getContentHash().length());
    }

    @Test
    void reconcileRemovesOrphanLedgerRowAndVectors() throws Exception {
        CorpusDocumentRecord orphan = insertRow("gone.md", CorpusDocumentStatus.INDEXED, "hash");
        orphan.setParsedPath(CorpusDocumentConstants.parsedRelativePath("gone.md"));
        Path parsed = corpusDir.resolve(orphan.getParsedPath());
        Files.createDirectories(parsed.getParent());
        Files.writeString(parsed, "old");
        mapper.updateById(orphan);

        ledger.reconcile(definition, corpusDir, null);

        assertTrue(ledger.findById(orphan.getId()).isEmpty());
        assertTrue(Files.notExists(parsed));
        verify(jdbcHelper).deleteByFile(anyString(), eq(String.valueOf(orphan.getId())));
    }

    @Test
    void contentHashChangeRevokesDownstreamToUploaded() throws Exception {
        Files.writeString(corpusDir.resolve("doc.md"), "v1");
        ledger.reconcile(definition, corpusDir, null);
        CorpusDocumentRecord row = ledger.findByPath(corpusKey, "doc.md").orElseThrow();
        row.setStatus(CorpusDocumentStatus.INDEXED.name());
        row.setParsedPath(CorpusDocumentConstants.parsedRelativePath("doc.md"));
        row.setChunkCount(3);
        row.setActiveGeneration("gen-old");
        mapper.updateById(row);
        Path parsed = corpusDir.resolve(row.getParsedPath());
        Files.createDirectories(parsed.getParent());
        Files.writeString(parsed, "parsed-v1");

        Files.writeString(corpusDir.resolve("doc.md"), "v2-changed");
        ledger.reconcile(definition, corpusDir, null);

        CorpusDocumentRecord refreshed = ledger.findByPath(corpusKey, "doc.md").orElseThrow();
        assertEquals(CorpusDocumentStatus.UPLOADED.name(), refreshed.getStatus());
        assertNull(refreshed.getParsedPath());
        assertNull(refreshed.getChunkCount());
        assertNull(refreshed.getActiveGeneration());
        assertTrue(Files.notExists(parsed));
        verify(jdbcHelper).deleteByFile(anyString(), eq(String.valueOf(row.getId())));
    }

    @Test
    void registerOrRefreshAfterImportOverwritesExisting() throws Exception {
        Files.writeString(corpusDir.resolve("a.md"), "first");
        ledger.registerOrRefreshAfterImport(corpusKey, corpusDir, "a.md", "u1");
        CorpusDocumentRecord first = ledger.findByPath(corpusKey, "a.md").orElseThrow();
        first.setStatus(CorpusDocumentStatus.PARSED.name());
        first.setParsedPath(CorpusDocumentConstants.parsedRelativePath("a.md"));
        mapper.updateById(first);
        Path parsed = corpusDir.resolve(first.getParsedPath());
        Files.createDirectories(parsed.getParent());
        Files.writeString(parsed, "old-parsed");

        Files.writeString(corpusDir.resolve("a.md"), "second");
        CorpusDocumentRecord after = ledger.registerOrRefreshAfterImport(
                corpusKey, corpusDir, "a.md", "u2");
        assertEquals(CorpusDocumentStatus.UPLOADED.name(), after.getStatus());
        assertEquals("u2", after.getCreatedBy());
        assertNull(after.getParsedPath());
    }

    @Test
    void recoverInterruptedResetsParsingAndIndexing() {
        CorpusDocumentRecord parsing = insertRow("p.md", CorpusDocumentStatus.PARSING, "h1");
        CorpusDocumentRecord indexing = insertRow("i.md", CorpusDocumentStatus.INDEXING, "h2");
        indexing.setBuildingGeneration("build-1");
        mapper.updateById(indexing);

        ledger.recoverInterrupted(corpusKey);

        assertEquals(CorpusDocumentStatus.UPLOADED.name(),
                ledger.findById(parsing.getId()).orElseThrow().getStatus());
        CorpusDocumentRecord recovered = ledger.findById(indexing.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), recovered.getStatus());
        assertNull(recovered.getBuildingGeneration());
        verify(jdbcHelper).deleteFileGeneration(
                anyString(), eq(String.valueOf(indexing.getId())), eq("build-1"));
    }

    @Test
    void claimStatusDelegatesToMapper() {
        CorpusDocumentRecord row = insertRow("c.md", CorpusDocumentStatus.UPLOADED, "h");
        assertTrue(ledger.claimStatus(
                row.getId(),
                java.util.List.of(CorpusDocumentStatus.UPLOADED),
                CorpusDocumentStatus.PARSING));
        assertEquals(CorpusDocumentStatus.PARSING.name(),
                ledger.findById(row.getId()).orElseThrow().getStatus());
    }

    private CorpusDocumentRecord insertRow(String path, CorpusDocumentStatus status, String hash) {
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey.value());
        row.setRelativePath(path);
        row.setFileSize(1L);
        row.setContentHash(hash);
        row.setStatus(status.name());
        row.setUploadedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        return mapper.selectById(row.getId());
    }
}
