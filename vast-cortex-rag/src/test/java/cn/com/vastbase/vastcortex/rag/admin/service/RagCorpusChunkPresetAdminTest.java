package cn.com.vastbase.vastcortex.rag.admin.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.admin.service.impl.RagCorpusAdminServiceImpl;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetSupport;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentCountService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RagCorpusChunkPresetAdminTest {

    @TempDir
    Path tempDir;

    private CorpusRegistry corpusRegistry;
    private CorpusDefinitionService definitionService;
    private ManagedCorpusIndexer managedIndexer;
    private CorpusDocumentLedgerService ledgerService;
    private RagCorpusAdminService service;
    private CorpusKey corpusKey;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        Path corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);

        corpusRegistry = mock(CorpusRegistry.class);
        definitionService = mock(CorpusDefinitionService.class);
        when(definitionService.countManaged()).thenReturn(0);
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
                definitionService,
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
    void createDefaultsGeneralAndAcceptsLaws() {
        when(corpusRegistry.find(any())).thenReturn(Optional.empty());

        service.createManagedCorpus(
                "demo_kb", "演示库", "", List.of(), ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN), 5);
        CorpusDefinition created = captureUpsert();
        assertEquals("general", ChunkPresetSupport.readRaw(created.chunkPolicy().paramsJson()));

        when(corpusRegistry.find(CorpusKey.of("laws_kb"))).thenReturn(Optional.empty());
        service.createManagedCorpus(
                "laws_kb", "法规库", "", List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN), 5, null, "laws");
        assertEquals("laws", ChunkPresetSupport.readRaw(captureUpsert().chunkPolicy().paramsJson()));
    }

    @Test
    void unknownPresetRejected() {
        when(corpusRegistry.find(any())).thenReturn(Optional.empty());
        assertThrows(VastCortexBadRequestException.class, () -> service.createManagedCorpus(
                "demo_kb", "演示库", "", List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN), 5, null, "raptor"));
        verify(corpusRegistry, never()).upsert(any());
    }

    @Test
    void updatePresetDoesNotTouchVectorsOrFileStatus() {
        CorpusDefinition existing = managed(false);
        when(corpusRegistry.find(corpusKey)).thenReturn(Optional.of(existing));

        service.patchCorpus(corpusKey, null, null, null, null, null, "qa");

        CorpusDefinition updated = captureUpsert();
        assertEquals("qa", ChunkPresetSupport.readRaw(updated.chunkPolicy().paramsJson()));
        assertFalse(updated.indexStale());
        verify(ledgerService, never()).update(any());
        verify(managedIndexer, never()).submitIndex(any(), any(), any());
        verify(managedIndexer, never()).submitReindexAll(any(), any());
    }

    @Test
    void bundledIgnoresProductPreset() {
        CorpusDefinition bundled = new CorpusDefinition(
                corpusKey, "规则", "", CorpusOrigin.BUNDLED, "rules", List.of(),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING), 5, 0, true, false);
        when(corpusRegistry.find(corpusKey)).thenReturn(Optional.of(bundled));

        service.patchCorpus(corpusKey, null, null, null, null, null, "laws");

        CorpusDefinition updated = captureUpsert();
        assertEquals(ChunkPolicyType.RULE_HEADING, updated.chunkPolicy().type());
        assertTrue(ChunkPresetSupport.readRaw(updated.chunkPolicy().paramsJson()) == null);
    }

    @Test
    void catalogHasSixEntries() {
        assertEquals(6, service.listChunkPresets().size());
    }

    private CorpusDefinition captureUpsert() {
        ArgumentCaptor<CorpusDefinition> captor = ArgumentCaptor.forClass(CorpusDefinition.class);
        verify(corpusRegistry, org.mockito.Mockito.atLeastOnce()).upsert(captor.capture());
        List<CorpusDefinition> all = captor.getAllValues();
        return all.get(all.size() - 1);
    }

    private CorpusDefinition managed(boolean indexStale) {
        return new CorpusDefinition(
                corpusKey, "演示库", "", CorpusOrigin.MANAGED, "demo_kb", List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN), 5, 0, true, indexStale);
    }
}
