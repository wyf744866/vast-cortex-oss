package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionServiceImpl;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class CorpusDocumentCountServiceTest {

    @TempDir
    Path tempDir;

    private CorpusRegistry registry;
    private CorpusDocumentCountService service;
    private CorpusKey corpusKey;

    @BeforeEach
    void setUp() throws Exception {
        DataSource dataSource = h2DataSource();
        createCorpusTable(dataSource);
        CorpusDefinitionService repository = new CorpusDefinitionServiceImpl(
                cn.com.vastbase.vastcortex.MybatisH2Support.mapper(dataSource, cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDefinitionMapper.class));
        registry = new CorpusRegistry(repository, mock(ApplicationEventPublisher.class));
        RagProperties properties = new RagProperties();
        properties.setKnowledgePath(tempDir.toString());
        service = new CorpusDocumentCountService(registry, new CorpusFileStore(), properties);
        corpusKey = CorpusKey.of("demo_kb");
        registry.upsert(new CorpusDefinition(
                corpusKey,
                "demo",
                "",
                CorpusOrigin.MANAGED,
                "demo_kb",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                5,
                0,
                true,
                false));
        Files.createDirectories(tempDir.resolve("demo_kb"));
    }

    @Test
    void reconcileUpdatesDocumentCountFromDisk() throws Exception {
        Files.writeString(tempDir.resolve("demo_kb/a.md"), "a", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("demo_kb/b.md"), "b", StandardCharsets.UTF_8);

        CorpusDefinition updated = service.reconcile(corpusKey);

        assertEquals(2, updated.documentCount());
        assertEquals(2, registry.find(corpusKey).orElseThrow().documentCount());
    }

    @Test
    void reconcileIgnoresHiddenAndUnsupportedExtensions() throws Exception {
        Files.writeString(tempDir.resolve("demo_kb/a.md"), "a", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("demo_kb/.DS_Store"), "x", StandardCharsets.UTF_8);
        Files.writeString(tempDir.resolve("demo_kb/readme"), "no ext", StandardCharsets.UTF_8);

        CorpusDefinition updated = service.reconcile(corpusKey);

        assertEquals(1, updated.documentCount());
    }

    private static DataSource h2DataSource() {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:doc_count_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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
