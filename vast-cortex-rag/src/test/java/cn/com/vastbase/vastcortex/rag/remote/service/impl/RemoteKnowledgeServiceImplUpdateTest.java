package cn.com.vastbase.vastcortex.rag.remote.service.impl;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.adapter.ragflow.RagflowKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.mapper.KnowledgeProjectMapper;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import cn.com.vastbase.vastcortex.rag.remote.probe.RemoteKnowledgeProbeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

/**
 * 留空 apiKey 保留库内密文回归（评审 C2 修复钉子）：update 传空串 / null 均不得把密文
 * 覆盖为 encrypt("")，须复用库内现值并在领域侧回填明文。
 */
class RemoteKnowledgeServiceImplUpdateTest {

    private static final String CRYPTO_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private JdbcTemplate jdbc;
    private RemoteKnowledgeServiceImpl service;
    private LlmCryptoService crypto;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:kb_update_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_remote_knowledge (
                    id VARCHAR(64) PRIMARY KEY,
                    name VARCHAR(128) NOT NULL,
                    type VARCHAR(32) NOT NULL,
                    base_url TEXT NOT NULL,
                    api_key TEXT,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    probe_status VARCHAR(32) DEFAULT 'UNPROBED',
                    probe_summary TEXT,
                    probe_message VARCHAR(512),
                    probe_failures INT DEFAULT 0,
                    last_probe_at TIMESTAMP,
                    last_ok_at TIMESTAMP,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    created_by VARCHAR(64) NOT NULL DEFAULT 'admin',
                    share_config TEXT
                )
                """);
        crypto = LlmCryptoService.withKey(CRYPTO_KEY);
        cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry registry =
                new cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry(
                        List.of(new RagflowKnowledgeAdapter()));
        RemoteKnowledgeConnectionMapper connectionMapper =
                MybatisH2Support.mapper(ds, RemoteKnowledgeConnectionMapper.class);
        service = new RemoteKnowledgeServiceImpl(
                connectionMapper,
                MybatisH2Support.mapper(ds, KnowledgeProjectMapper.class),
                crypto,
                mock(ConfigRevisionService.class),
                mock(RemoteKnowledgeProbeService.class),
                registry,
                new cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeConnectionAccess(
                        connectionMapper, crypto, registry));
    }

    @Test
    void updateWithBlankApiKeyKeepsStoredCipher() {
        RemoteKnowledgeConnection created = service.create(connection("any", "sk-original"));
        String id = created.getId();
        String cipherBefore = jdbc.queryForObject(
                "SELECT api_key FROM vast_cortex.vc_remote_knowledge WHERE id = ?", String.class, id);

        // 留空更新（模拟后台编辑不重填密钥）
        RemoteKnowledgeConnection updated = connection(id, "");
        RemoteKnowledgeConnection saved = service.update(updated);

        String cipherAfter = jdbc.queryForObject(
                "SELECT api_key FROM vast_cortex.vc_remote_knowledge WHERE id = ?", String.class, id);
        assertNotNull(cipherAfter);
        // 密文原样保留（未被 encrypt("") 覆盖），领域侧回填原明文
        assertEquals(cipherBefore, cipherAfter);
        assertEquals("sk-original", saved.getApiKey());
        assertEquals("sk-original", crypto.decrypt(cipherAfter));
    }

    @Test
    void updateWithNewApiKeySucceedsWhenStoredCipherIsCorrupt() {
        RemoteKnowledgeConnection created = service.create(connection("any", "sk-original"));
        String id = created.getId();
        jdbc.update(
                "UPDATE vast_cortex.vc_remote_knowledge SET api_key = ? WHERE id = ?",
                "not-a-valid-cipher",
                id);

        RemoteKnowledgeConnection updated = connection(id, "sk-repaired");
        RemoteKnowledgeConnection saved = service.update(updated);

        assertEquals("sk-repaired", saved.getApiKey());
        assertEquals("sk-repaired", crypto.decrypt(jdbc.queryForObject(
                "SELECT api_key FROM vast_cortex.vc_remote_knowledge WHERE id = ?", String.class, id)));
    }

    private static RemoteKnowledgeConnection connection(String id, String apiKey) {
        RemoteKnowledgeConnection connection = new RemoteKnowledgeConnection();
        connection.setId(id);
        connection.setName("n-" + id);
        connection.setBaseUrl("https://" + id);
        connection.setApiKey(apiKey);
        connection.setEnabled(true);
        return connection;
    }
}
