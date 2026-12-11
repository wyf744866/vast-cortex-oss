package cn.com.vastbase.vastcortex.evaluation.service.impl;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationConnectionMapper;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationProjectMapper;
import cn.com.vastbase.vastcortex.evaluation.probe.EvaluationProbeService;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

/**
 * 清空 publicKey 与留空 secretKey 回归钉子：publicKey 传 null 依赖
 * FieldStrategy.ALWAYS 写 NULL 而非被 MyBatis-Plus 默认策略跳过；secretKey
 * 留空须复用库内密文并在领域侧回填明文。
 */
class EvaluationServiceImplUpdateTest {

    private static final String CRYPTO_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private JdbcTemplate jdbc;
    private EvaluationServiceImpl service;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:eval_update_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_evaluation (
                    id VARCHAR(64) PRIMARY KEY,
                    name VARCHAR(128) NOT NULL,
                    type VARCHAR(32) NOT NULL,
                    base_url TEXT NOT NULL,
                    public_key TEXT,
                    secret_key TEXT,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    probe_status VARCHAR(32) NOT NULL DEFAULT 'UNPROBED',
                    probe_summary TEXT,
                    probe_message VARCHAR(512),
                    probe_failures INT NOT NULL DEFAULT 0,
                    last_probe_at TIMESTAMP,
                    last_ok_at TIMESTAMP,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    CONSTRAINT chk_vc_evaluation_type CHECK (type = 'langfuse')
                )
                """);
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_evaluation_project (
                    evaluation_id VARCHAR(64) NOT NULL,
                    project_name VARCHAR(128) NOT NULL,
                    PRIMARY KEY (evaluation_id, project_name)
                )
                """);
        service = new EvaluationServiceImpl(
                MybatisH2Support.mapper(ds, EvaluationConnectionMapper.class),
                MybatisH2Support.mapper(ds, EvaluationProjectMapper.class),
                LlmCryptoService.withKey(CRYPTO_KEY),
                mock(ApiKeyService.class),
                mock(ConfigRevisionService.class),
                mock(EvaluationProbeService.class));
    }

    @Test
    void updateClearsPublicKeyAndKeepsBlankSecretCipher() {
        EvaluationConnection created = connection(null, "pk-original", "sk-original");
        service.create(created);
        String id = created.getId();
        String cipherBefore = jdbc.queryForObject(
                "SELECT secret_key FROM vast_cortex.vc_evaluation WHERE id = ?", String.class, id);
        assertNotNull(cipherBefore);

        // 更新：publicKey 传 null（清空），secretKey 留空（保留库内密文）
        EvaluationConnection updated = connection(id, null, "");
        updated.setEnabled(false);
        service.update(updated);

        // publicKey 清空依赖 ALWAYS 真实写 NULL
        assertNull(jdbc.queryForObject(
                "SELECT public_key FROM vast_cortex.vc_evaluation WHERE id = ?", String.class, id));
        // secretKey 密文原样保留，领域侧回填原明文
        assertEquals(cipherBefore, jdbc.queryForObject(
                "SELECT secret_key FROM vast_cortex.vc_evaluation WHERE id = ?", String.class, id));
        assertEquals("sk-original", updated.getSecretKey());
    }

    private static EvaluationConnection connection(String id, String publicKey, String secretKey) {
        EvaluationConnection connection = new EvaluationConnection();
        connection.setId(id);
        connection.setName("eval-" + (id == null ? "new" : id));
        connection.setBaseUrl("https://langfuse.example");
        connection.setPublicKey(publicKey);
        connection.setSecretKey(secretKey);
        connection.setEnabled(true);
        return connection;
    }
}
