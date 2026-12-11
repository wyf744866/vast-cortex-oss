package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.mapper.ModelConfigMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 模型目录领域/表行转换与加解密往返（原 ModelConfigRepositoryTest 随迁）。
 */
class ModelConfigServiceImplTest {

    private static final String CRYPTO_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private JdbcTemplate jdbc;
    private LlmCryptoService crypto;
    private ModelConfigServiceImpl service;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:llm_repo_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.llm_model_config (
                    id VARCHAR(64) PRIMARY KEY,
                    name VARCHAR(128),
                    model_type VARCHAR(16) NOT NULL,
                    config VARCHAR(4000) NOT NULL DEFAULT '{}',
                    api_key TEXT,
                    provider_id VARCHAR(64),
                    vision BOOLEAN NOT NULL DEFAULT FALSE,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    probe_status VARCHAR(32) NOT NULL DEFAULT 'UNPROBED',
                    probe_summary CLOB,
                    probe_message VARCHAR(512),
                    probe_failures INT NOT NULL DEFAULT 0,
                    last_probe_at TIMESTAMP,
                    last_ok_at TIMESTAMP,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        crypto = LlmCryptoService.withKey(CRYPTO_KEY);
        service = new ModelConfigServiceImpl(MybatisH2Support.mapper(ds, ModelConfigMapper.class), crypto);
    }

    @Test
    void findByIdDecryptsApiKeyAndReadsJsonConfig() {
        String cipher = crypto.encrypt("sk-plain");
        assertNotEquals("sk-plain", cipher);
        insertChat("m1", cipher);

        ModelConfig loaded = service.findById("m1").orElseThrow();
        assertEquals("sk-plain", loaded.getApiKey());
        assertEquals(ModelType.CHAT, loaded.getModelType());
        assertEquals("https://m1", loaded.getBaseUrl());
        assertEquals("model", loaded.getModel());
        assertTrue(loaded.isEnabled());
    }

    @Test
    void saveRoundTripChatViaService() {
        ModelConfig cfg = new ModelConfig(
                "c1", "chat-1", ModelType.CHAT, "https://x", "sk", "m", 0.2, null);
        service.save(cfg);
        ModelConfig loaded = service.findById("c1").orElseThrow();
        assertEquals(0.2d, loaded.getTemperature());
        assertEquals("https://x", loaded.getBaseUrl());
    }

    @Test
    void saveRoundTripPlainPathStyle() {
        ModelConfig cfg = new ModelConfig(
                "c2", "chat-2", ModelType.CHAT, "http://gw:8080", "sk", "m", 0.0, null);
        cfg.setPathStyle(PathStyle.PLAIN);
        service.save(cfg);

        ModelConfig loaded = service.findById("c2").orElseThrow();
        assertEquals(PathStyle.PLAIN, loaded.getPathStyle());
    }

    @Test
    void legacyConfigWithoutPathStyleReadsAsAuto() {
        insertChat("legacy", crypto.encrypt("k"));
        ModelConfig loaded = service.findById("legacy").orElseThrow();
        assertEquals(PathStyle.AUTO, loaded.getPathStyle());
    }

    @Test
    void saveUnbindsProviderIdToNull() {
        ModelConfig bound = new ModelConfig("c3", "chat-3", ModelType.CHAT, "https://x", "sk", "m", 0.0, null);
        bound.setProviderId("provider-a");
        service.save(bound);
        assertEquals("provider-a", jdbc.queryForObject(
                "SELECT provider_id FROM vast_cortex.llm_model_config WHERE id = ?", String.class, "c3"));

        // 解绑：providerId 传 null，依赖 FieldStrategy.ALWAYS 写 NULL 而非被默认策略跳过
        ModelConfig unbound = new ModelConfig("c3", "chat-3", ModelType.CHAT, "https://x", "sk", "m", 0.0, null);
        service.save(unbound);

        assertNull(jdbc.queryForObject(
                "SELECT provider_id FROM vast_cortex.llm_model_config WHERE id = ?", String.class, "c3"));
    }

    private void insertChat(String id, String encryptedKey) {
        jdbc.update(
                "INSERT INTO vast_cortex.llm_model_config "
                        + "(id, name, model_type, config, api_key) "
                        + "VALUES (?, ?, 'chat', ?, ?)",
                id, id + "-name",
                "{\"baseUrl\":\"https://" + id + "\",\"model\":\"model\",\"temperature\":0.0}",
                encryptedKey);
    }
}
