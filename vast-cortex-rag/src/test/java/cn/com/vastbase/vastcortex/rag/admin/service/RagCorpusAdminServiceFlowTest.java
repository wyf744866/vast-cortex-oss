package cn.com.vastbase.vastcortex.rag.admin.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeQuery;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.api.RetrievalHitItem;
import cn.com.vastbase.vastcortex.rag.api.RetrievalSource;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.MdDocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.TxtDocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentCountService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionServiceImpl;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.service.ManagedCorpusProvisioner;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusImportResult;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.model.RagSearchResultView;
import cn.com.vastbase.vastcortex.rag.admin.service.impl.RagCorpusAdminServiceImpl;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import cn.com.vastbase.vastcortex.rag.vector.ingest.VectorIndexIngestor;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 场景库管理面集成流：创建 MANAGED 库 → 导入 → rebuild → 试搜。
 */
class RagCorpusAdminServiceFlowTest {

    private static final String CORPUS_KEY = "demo_kb";

    @TempDir
    Path tempDir;

    private RagCorpusAdminService service;
    private CorpusKey corpusKey;
    private VectorIndexIngestor vectorIndexIngestor;
    private ManagedCorpusProvisioner provisioner;
    private KnowledgeRetrieve knowledgeRetrieve;

    @BeforeEach
    void setUp() {
        DataSource dataSource = h2DataSource();
        createCorpusTable(dataSource);
        CorpusDefinitionService definitionRepository = new CorpusDefinitionServiceImpl(
                cn.com.vastbase.vastcortex.MybatisH2Support.mapper(dataSource, cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDefinitionMapper.class));
        CorpusRegistry corpusRegistry = new CorpusRegistry(definitionRepository, mock(ApplicationEventPublisher.class));
        corpusRegistry.reload();

        CorpusFileStore fileStore = new CorpusFileStore();
        provisioner = mock(ManagedCorpusProvisioner.class);
        vectorIndexIngestor = mock(VectorIndexIngestor.class);
        ManagedCorpusIndexer managedIndexer = mock(ManagedCorpusIndexer.class);
        when(vectorIndexIngestor.managedIndexer()).thenReturn(managedIndexer);
        VectorIndexStateHolder stateHolder = mock(VectorIndexStateHolder.class);
        knowledgeRetrieve = mock(KnowledgeRetrieve.class);
        DocumentParserRegistry parserRegistry = new DocumentParserRegistry(
                List.of(new TxtDocumentParser(), new MdDocumentParser()));

        RagProperties properties = new RagProperties();
        properties.setKnowledgePath(tempDir.toString());

        CorpusDocumentCountService documentCountService =
                new CorpusDocumentCountService(corpusRegistry, fileStore, properties);
        CorpusDocumentLedgerService ledgerService = mock(CorpusDocumentLedgerService.class);
        cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper documentMapper =
                mock(cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper.class);

        when(stateHolder.snapshot(any())).thenReturn(
                new VectorIndexSnapshot(VectorIndexStatus.EMPTY, "", "", null, "", 0L));
        when(ledgerService.stats(any())).thenReturn(
                cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentStats.empty());

        service = new RagCorpusAdminServiceImpl(
                corpusRegistry,
                definitionRepository,
                fileStore,
                provisioner,
                vectorIndexIngestor,
                stateHolder,
                knowledgeRetrieve,
                parserRegistry,
                documentCountService,
                ledgerService,
                documentMapper,
                properties);
        corpusKey = CorpusKey.of(CORPUS_KEY);
        when(ledgerService.countDocuments(corpusKey)).thenReturn(1);
    }

    @Test
    void managedCorpusCreateImportRebuildSearch() throws Exception {
        RagCorpusDetailView created = service.createManagedCorpus(
                CORPUS_KEY,
                "演示库",
                "集成测试",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                5);
        assertEquals(CORPUS_KEY, created.key());
        assertEquals(CorpusOrigin.MANAGED, created.origin());
        verify(provisioner).provisionVectorTable(corpusKey);

        String body = "# Demo\n\nhello corpus platform";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        CorpusImportResult imported = service.importFile(
                corpusKey,
                "demo.md",
                new ByteArrayInputStream(bytes),
                bytes.length);
        assertEquals(1, imported.imported().size());
        assertTrue(imported.skipped().isEmpty());

        RagCorpusDetailView afterImport = service.getCorpus(corpusKey);
        assertEquals(1, afterImport.documentCount());

        org.mockito.Mockito.doThrow(new VastCortexConflictException(
                        "MANAGED 语料不支持整库 rebuild，请使用 documents/* 文件动作: " + corpusKey))
                .when(vectorIndexIngestor).requestRebuild(corpusKey, false);
        assertThrows(VastCortexConflictException.class,
                () -> service.requestRebuild(corpusKey, false));

        when(knowledgeRetrieve.isAvailable(corpusKey)).thenReturn(true);
        when(knowledgeRetrieve.searchHits(any(KnowledgeQuery.class))).thenReturn(
                List.of(new RetrievalHitItem("hello corpus platform", 0.92, RetrievalSource.VECTOR)));

        RagSearchResultView search = service.search(corpusKey, "hello", Map.of(), 3);
        assertEquals(1, search.hitCount());
        assertEquals(RetrievalSource.VECTOR, search.source());
        assertTrue(search.corpusAvailable());
        assertFalse(search.content().isBlank());
        assertEquals(1, search.hits().size());
        assertEquals(0.92, search.hits().get(0).score());
    }

    private static DataSource h2DataSource() {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:rag_corpus_flow_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
    }

    private static void createCorpusTable(DataSource dataSource) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute(
                "CREATE TABLE IF NOT EXISTS vast_cortex.rag_corpus_definition ("
                        + "corpus_key VARCHAR(31) PRIMARY KEY, "
                        + "display_name VARCHAR(255) NOT NULL, "
                        + "description CLOB, "
                        + "origin VARCHAR(16) NOT NULL, "
                        + "directory_name VARCHAR(255) NOT NULL, "
                        + "filter_keys_json CLOB NOT NULL DEFAULT '[]', "
                        + "chunk_policy_type VARCHAR(32) NOT NULL, "
                        + "chunk_policy_params CLOB, "
                        + "top_k INT NOT NULL DEFAULT 0, "
                        + "document_count INT NOT NULL DEFAULT 0, "
                        + "enabled BOOLEAN NOT NULL DEFAULT TRUE, "
                        + "index_stale BOOLEAN NOT NULL DEFAULT FALSE, "
                        + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                        + "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP, "
                        + "created_by VARCHAR(64) NOT NULL DEFAULT 'admin', "
                        + "share_config TEXT)");
    }
}
