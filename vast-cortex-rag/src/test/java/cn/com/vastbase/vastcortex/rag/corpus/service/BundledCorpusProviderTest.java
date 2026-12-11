package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class BundledCorpusProviderTest {

    @TempDir
    Path tempDir;

    private CorpusDefinitionService repository;
    private BundledCorpusProvider provider;

    @BeforeEach
    void setUp() {
        DataSource dataSource = h2DataSource();
        createCorpusTable(dataSource);
        repository = new CorpusDefinitionServiceImpl(
                cn.com.vastbase.vastcortex.MybatisH2Support.mapper(
                        dataSource, cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDefinitionMapper.class));
        CorpusRegistry registry = new CorpusRegistry(repository, mock(ApplicationEventPublisher.class));
        RagProperties properties = new RagProperties();
        properties.setKnowledgePath(tempDir.toString());
        CorpusFileStore fileStore = new CorpusFileStore();
        CorpusDocumentCountService documentCountService =
                new CorpusDocumentCountService(registry, fileStore, properties);
        provider = new BundledCorpusProvider(repository, registry, documentCountService);
    }

    @Test
    void doesNotSeedRuleOrManualOnStartup() {
        provider.ensureBundledCorporaLoaded();

        assertTrue(repository.findByKey(BundledCorpusKeys.RULE).isEmpty());
        assertTrue(repository.findByKey(BundledCorpusKeys.MANUAL).isEmpty());
    }

    @Test
    void removesRetiredBundledDefinitionsIncludingRuleAndManual() {
        repository.upsert(new CorpusDefinition(
                CorpusKey.of("product_howto"),
                "产品上手",
                "",
                CorpusOrigin.BUNDLED,
                "product-howto",
                List.of("product", "target_version"),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                0,
                true,
                false));
        repository.upsert(new CorpusDefinition(
                BundledCorpusKeys.RULE,
                "转换规则",
                "",
                CorpusOrigin.BUNDLED,
                "convert-rule",
                List.of("source_db"),
                ChunkPolicy.of(ChunkPolicyType.RULE_HEADING),
                0,
                0,
                true,
                false));
        repository.upsert(new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "目标库语法手册",
                "",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of("target_version"),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false));

        provider.ensureBundledCorporaLoaded();

        assertTrue(repository.findByKey(CorpusKey.of("product_howto")).isEmpty());
        assertTrue(repository.findByKey(BundledCorpusKeys.RULE).isEmpty());
        assertTrue(repository.findByKey(BundledCorpusKeys.MANUAL).isEmpty());
    }

    private static DataSource h2DataSource() {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:bundled_corpus_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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
