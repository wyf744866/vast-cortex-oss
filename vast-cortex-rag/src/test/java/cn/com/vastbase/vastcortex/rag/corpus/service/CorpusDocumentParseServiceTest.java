package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.corpus.CorpusDocumentH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.constant.CorpusDocumentConstants;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.MdDocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 解析服务：空文本、产物落盘、reparse 失败保留旧产物。
 */
class CorpusDocumentParseServiceTest {

    @TempDir
    Path tempDir;

    private CorpusKey corpusKey;
    private Path corpusDir;
    private CorpusDocumentMapper mapper;
    private CorpusDocumentLedgerService ledger;
    private VectorStoreJdbcHelper jdbcHelper;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);
        DataSource ds = CorpusDocumentH2Support.dataSource("parse");
        mapper = CorpusDocumentH2Support.mapper(ds);
        jdbcHelper = mock(VectorStoreJdbcHelper.class);
        when(jdbcHelper.deleteByFile(anyString(), anyString())).thenReturn(1);
        ledger = new CorpusDocumentLedgerService(mapper, new CorpusFileStore(), jdbcHelper);
    }

    @Test
    void emptyTextBecomesErrorParsing() throws Exception {
        Files.writeString(corpusDir.resolve("empty.md"), "   \n");
        CorpusDocumentRecord row = insertParsing("empty.md");
        CorpusDocumentParseService service = new CorpusDocumentParseService(
                ledger, new DocumentParserRegistry(List.of(new MdDocumentParser())));

        service.executeParse(corpusKey, corpusDir, row.getId(), false);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_PARSING.name(), after.getStatus());
        assertTrue(after.getErrorMessage().contains("未提取到文本"));
    }

    @Test
    void successfulParseWritesArtifactAtomically() throws Exception {
        Files.writeString(corpusDir.resolve("ok.md"), "# Title\n\nbody");
        CorpusDocumentRecord row = insertParsing("ok.md");
        CorpusDocumentParseService service = new CorpusDocumentParseService(
                ledger, new DocumentParserRegistry(List.of(new MdDocumentParser())));

        service.executeParse(corpusKey, corpusDir, row.getId(), false);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), after.getStatus());
        assertEquals(CorpusDocumentConstants.parsedRelativePath("ok.md"), after.getParsedPath());
        Path parsed = corpusDir.resolve(after.getParsedPath());
        assertTrue(Files.isRegularFile(parsed));
        assertTrue(Files.readString(parsed).contains("Title"));
        assertTrue(Files.list(parsed.getParent())
                .noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
    }

    @Test
    void reparseFailureKeepsPreviousArtifactAndVectors() throws Exception {
        Files.writeString(corpusDir.resolve("keep.md"), "# keep");
        CorpusDocumentRecord row = insertParsing("keep.md");
        String parsedRel = CorpusDocumentConstants.parsedRelativePath("keep.md");
        Path parsed = corpusDir.resolve(parsedRel);
        Files.createDirectories(parsed.getParent());
        Files.writeString(parsed, "old-parsed-content");
        row.setParsedPath(parsedRel);
        row.setActiveGeneration("gen-live");
        row.setChunkCount(2);
        mapper.updateById(row);

        AtomicInteger calls = new AtomicInteger();
        DocumentParser failing = new DocumentParser() {
            @Override
            public List<String> extensions() {
                return List.of("md");
            }

            @Override
            public List<Document> parse(CorpusFileRef file) throws IOException {
                if (calls.incrementAndGet() >= 1) {
                    throw new IOException("boom-parse");
                }
                return List.of();
            }
        };
        CorpusDocumentParseService service = new CorpusDocumentParseService(
                ledger, new DocumentParserRegistry(List.of(failing)));

        service.executeParse(corpusKey, corpusDir, row.getId(), true);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_PARSING.name(), after.getStatus());
        assertEquals(parsedRel, after.getParsedPath());
        assertEquals("gen-live", after.getActiveGeneration());
        assertEquals(2, after.getChunkCount());
        assertEquals("old-parsed-content", Files.readString(parsed));
        // 失败路径不应清向量
        org.mockito.Mockito.verify(jdbcHelper, org.mockito.Mockito.never())
                .deleteByFile(anyString(), anyString());
    }

    @Test
    void reparseSuccessClearsVectors() throws Exception {
        Files.writeString(corpusDir.resolve("re.md"), "# new");
        CorpusDocumentRecord row = insertParsing("re.md");
        row.setParsedPath(CorpusDocumentConstants.parsedRelativePath("re.md"));
        row.setActiveGeneration("old-gen");
        mapper.updateById(row);
        Path oldParsed = corpusDir.resolve(row.getParsedPath());
        Files.createDirectories(oldParsed.getParent());
        Files.writeString(oldParsed, "stale");

        CorpusDocumentParseService service = new CorpusDocumentParseService(
                ledger, new DocumentParserRegistry(List.of(new MdDocumentParser())));
        service.executeParse(corpusKey, corpusDir, row.getId(), true);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), after.getStatus());
        assertNull(after.getActiveGeneration());
        verify(jdbcHelper).deleteByFile(anyString(), org.mockito.ArgumentMatchers.eq(String.valueOf(row.getId())));
        assertTrue(Files.readString(corpusDir.resolve(after.getParsedPath())).contains("new"));
    }

    private CorpusDocumentRecord insertParsing(String path) {
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey.value());
        row.setRelativePath(path);
        row.setFileSize(1L);
        row.setContentHash("h");
        row.setStatus(CorpusDocumentStatus.PARSING.name());
        row.setUploadedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        return mapper.selectById(row.getId());
    }
}
