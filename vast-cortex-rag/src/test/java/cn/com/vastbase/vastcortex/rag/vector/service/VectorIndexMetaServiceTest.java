package cn.com.vastbase.vastcortex.rag.vector.service;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import cn.com.vastbase.vastcortex.rag.vector.mapper.RagIndexMetaMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * rag_index_meta 表行读写（原 VectorIndexMetaRepositoryTest 随迁，经 Mapper + ServiceImpl）。
 */
class VectorIndexMetaServiceTest {

    private JdbcTemplate jdbc;
    private VectorIndexMetaService service;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:rag_meta_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.rag_index_meta (
                    id               VARCHAR(32)  NOT NULL DEFAULT 'default',
                    status           VARCHAR(16)  NOT NULL DEFAULT 'EMPTY',
                    corpus_hash      VARCHAR(128),
                    embed_model_id   VARCHAR(64),
                    embed_dimensions INT,
                    message          TEXT,
                    updated_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY (id)
                )
                """);
        service = new VectorIndexMetaServiceImpl(
                MybatisH2Support.mapper(ds, RagIndexMetaMapper.class));
    }

    @Test
    void loadReturnsRowKeyedByCorpus() {
        jdbc.update(
                "INSERT INTO vast_cortex.rag_index_meta "
                        + "(id, status, corpus_hash, embed_model_id, embed_dimensions, message) "
                        + "VALUES ('rule', 'READY', 'abc', 'emb', 8, 'ok')");

        VectorIndexSnapshot snap = service.load(BundledCorpusKeys.RULE);
        assertEquals(VectorIndexStatus.READY, snap.status());
        assertEquals("abc", snap.corpusHash());
        assertEquals("emb", snap.embedModelId());
        assertEquals(8, snap.embedDimensions());
        assertEquals("ok", snap.message());
        assertTrue(snap.updatedAtEpochMs() > 0L);
    }

    @Test
    void loadEmptyReturnsNull() {
        assertNull(service.load(BundledCorpusKeys.RULE));
    }

    @Test
    void loadTableMissingReturnsNull() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:rag_meta_missing_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        assertNull(new VectorIndexMetaServiceImpl(
                MybatisH2Support.mapper(ds, RagIndexMetaMapper.class)).load(BundledCorpusKeys.RULE));
    }

    @Test
    void persistPerCorpusRowsDoNotCollide() {
        service.persist(BundledCorpusKeys.RULE, VectorIndexStatus.READY, "rule-h", "emb", 8, "ready");
        service.persist(BundledCorpusKeys.MANUAL, VectorIndexStatus.BUILDING, "manual-h", "emb", 8, "building");

        assertEquals(VectorIndexStatus.READY, service.load(BundledCorpusKeys.RULE).status());
        assertEquals("rule-h", service.load(BundledCorpusKeys.RULE).corpusHash());
        assertEquals(VectorIndexStatus.BUILDING, service.load(BundledCorpusKeys.MANUAL).status());
        assertEquals("manual-h", service.load(BundledCorpusKeys.MANUAL).corpusHash());
    }

    @Test
    void persistUpdateHitsSameCorpusRow() {
        service.persist(BundledCorpusKeys.RULE, VectorIndexStatus.BUILDING, "h", "m", 8, "building");
        service.persist(BundledCorpusKeys.RULE, VectorIndexStatus.READY, "h", "m", 8, "ready");

        VectorIndexSnapshot snap = service.load(BundledCorpusKeys.RULE);
        assertEquals(VectorIndexStatus.READY, snap.status());
        assertEquals("ready", snap.message());
    }

    @Test
    void metaKeyIsLowercaseNameNotDirectory() {
        // 行键为稳定 metaKey（rule/manual），不得用目录名 convert-rule
        assertEquals("rule", BundledCorpusKeys.RULE.metaKey());
        assertEquals("manual", BundledCorpusKeys.MANUAL.metaKey());
    }
}
