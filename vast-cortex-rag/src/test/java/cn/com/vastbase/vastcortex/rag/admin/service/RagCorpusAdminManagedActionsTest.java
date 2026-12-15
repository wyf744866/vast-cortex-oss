package cn.com.vastbase.vastcortex.rag.admin.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentActionResult;
import cn.com.vastbase.vastcortex.rag.admin.service.impl.RagCorpusAdminServiceImpl;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentCountService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 自建库管理动作：indexStale 与入队顺序、重解析准入。
 */
class RagCorpusAdminManagedActionsTest {

    @TempDir
    Path tempDir;

    private CorpusRegistry corpusRegistry;
    private CorpusDocumentLedgerService ledgerService;
    private ManagedCorpusIndexer managedIndexer;
    private RagCorpusAdminService service;
    private CorpusKey corpusKey;
    private Path corpusDir;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);

        corpusRegistry = mock(CorpusRegistry.class);
        ledgerService = mock(CorpusDocumentLedgerService.class);
        managedIndexer = mock(ManagedCorpusIndexer.class);
        VectorIndexIngestor ingestor = mock(VectorIndexIngestor.class);
        when(ingestor.managedIndexer()).thenReturn(managedIndexer);

        CorpusFileStore fileStore = mock(CorpusFileStore.class);
        when(fileStore.ensureCorpusDirectory(any(), any())).thenReturn(corpusDir);

        RagProperties properties = new RagProperties();
        properties.setKnowledgePath(tempDir.toString());

        service = new RagCorpusAdminServiceImpl(
                corpusRegistry,
                mock(CorpusDefinitionService.class),
                fileStore,
                mock(ManagedCorpusProvisioner.class),
                ingestor,
                mock(VectorIndexStateHolder.class),
                mock(KnowledgeRetrieve.class),
                mock(DocumentParserRegistry.class),
                mock(CorpusDocumentCountService.class),
                ledgerService,
                mock(CorpusDocumentMapper.class),
                properties);
    }

    @Test
    void reindexAllClearsIndexStaleOnlyAfterSubmitSucceeds() {
        CorpusDefinition stale = managedDefinition(true);
        when(corpusRegistry.find(corpusKey)).thenReturn(Optional.of(stale));

        service.reindexAll(corpusKey);

        verify(managedIndexer).submitReindexAll(any(), eq(corpusDir));
        verify(corpusRegistry).upsert(stale.withIndexStale(false));
    }

    @Test
    void reindexAllKeepsIndexStaleWhenQueueFull() {
        CorpusDefinition stale = managedDefinition(true);
        when(corpusRegistry.find(corpusKey)).thenReturn(Optional.of(stale));
        doThrow(new VastCortexConflictException("managed corpus task queue is full: " + corpusKey))
                .when(managedIndexer).submitReindexAll(any(), any());

        assertThrows(VastCortexConflictException.class, () -> service.reindexAll(corpusKey));
        verify(corpusRegistry, never()).upsert(any());
    }

    @Test
    void reparseAcceptsErrorParsingStatus() {
        when(corpusRegistry.find(corpusKey)).thenReturn(Optional.of(managedDefinition(false)));
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setId(9L);
        row.setCorpusKey(corpusKey.value());
        row.setStatus(CorpusDocumentStatus.ERROR_PARSING.name());
        when(ledgerService.findById(9L)).thenReturn(Optional.of(row));
        when(ledgerService.claimStatus(
                eq(9L), eq(CorpusDocumentStatus.REPARSE_FROM), eq(CorpusDocumentStatus.PARSING)))
                .thenReturn(true);

        CorpusDocumentActionResult result = service.reparse(corpusKey, "9");

        assertEquals(List.of(9L), result.accepted());
        assertTrue(result.skipped().isEmpty());
        verify(managedIndexer).submitParse(eq(corpusKey), eq(corpusDir), eq(9L), eq(true));
    }

    private CorpusDefinition managedDefinition(boolean indexStale) {
        return new CorpusDefinition(
                corpusKey,
                "演示库",
                "",
                CorpusOrigin.MANAGED,
                "demo_kb",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                5,
                0,
                true,
                indexStale);
    }
}
