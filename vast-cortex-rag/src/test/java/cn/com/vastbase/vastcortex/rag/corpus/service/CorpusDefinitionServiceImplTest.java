package cn.com.vastbase.vastcortex.rag.corpus.service;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDefinitionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * rag_corpus_definition 读写（原 CorpusDefinitionRepositoryTest 随迁，经 Mapper + ServiceImpl；
 * 坏行跳过 / BUNDLED 坏行 fail-fast 语义保持）。
 */
class CorpusDefinitionServiceImplTest {

    private CorpusDefinitionService service;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DataSource dataSource = h2DataSource();
        jdbc = new JdbcTemplate(dataSource);
        createCorpusTable();
        service = new CorpusDefinitionServiceImpl(
                MybatisH2Support.mapper(dataSource, CorpusDefinitionMapper.class));
    }

    @Test
    void findAllSkipsInvalidManagedRow() {
        jdbc.update(
                "INSERT INTO vast_cortex.rag_corpus_definition "
                        + "(corpus_key, display_name, origin, directory_name, chunk_policy_type, enabled, index_stale) "
                        + "VALUES ('good_kb', 'good', 'MANAGED', 'good_kb', 'GENERIC_TOKEN', TRUE, FALSE)");
        jdbc.update(
                "INSERT INTO vast_cortex.rag_corpus_definition "
                        + "(corpus_key, display_name, origin, directory_name, chunk_policy_type, enabled, index_stale) "
                        + "VALUES ('bad_kb', 'bad', 'MANAGED', 'bad_kb', 'NOT_A_POLICY', TRUE, FALSE)");

        List<CorpusDefinition> all = service.findAll();
        assertEquals(1, all.size());
        assertEquals("good_kb", all.get(0).key().value());
    }

    @Test
    void findAllFailsFastOnInvalidBundledRow() {
        jdbc.update(
                "INSERT INTO vast_cortex.rag_corpus_definition "
                        + "(corpus_key, display_name, origin, directory_name, chunk_policy_type, enabled, index_stale) "
                        + "VALUES ('rule', 'rule', 'BUNDLED', 'convert-rule', 'NOT_A_POLICY', TRUE, FALSE)");

        assertThrows(IllegalStateException.class, service::findAll);
    }

    private static DataSource h2DataSource() {
        return new DriverManagerDataSource(
                "jdbc:h2:mem:corpus_repo_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
    }

    private void createCorpusTable() {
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
