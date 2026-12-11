package cn.com.vastbase.vastcortex.mcp.service.impl;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.mapper.McpProjectMapper;
import cn.com.vastbase.vastcortex.mcp.mapper.RemoteMcpEndpointMapper;
import cn.com.vastbase.vastcortex.mcp.client.McpClient;
import cn.com.vastbase.vastcortex.mcp.event.RemoteMcpChangedEvent;
import cn.com.vastbase.vastcortex.mcp.probe.RemoteMcpProbeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 可空列更新回归（评审 C1/C2 修复钉子）：description / headers 置空必须落 NULL
 * （updateById 的 NOT_NULL 默认策略会跳过 null 列——实体列已标 updateStrategy = ALWAYS）；
 * apiKey 留空必须保留库内密文。
 */
class RemoteMcpServiceImplUpdateTest {

    private static final String CRYPTO_KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    private JdbcTemplate jdbc;
    private RemoteMcpServiceImpl service;
    private LlmCryptoService crypto;
    private ApplicationEventPublisher events;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:mcp_update_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_remote_mcp (
                    id VARCHAR(64) PRIMARY KEY,
                    name VARCHAR(128) NOT NULL,
                    description TEXT,
                    endpoint TEXT NOT NULL,
                    protocol VARCHAR(16) NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    timeout INTEGER NOT NULL,
                    headers TEXT,
                    api_key TEXT,
                    probe_status VARCHAR(32) DEFAULT 'UNPROBED',
                    probe_summary TEXT,
                    probe_message VARCHAR(512),
                    probe_failures INT DEFAULT 0,
                    last_probe_at TIMESTAMP,
                    last_ok_at TIMESTAMP,
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """);
        crypto = LlmCryptoService.withKey(CRYPTO_KEY);
        events = mock(ApplicationEventPublisher.class);
        service = new RemoteMcpServiceImpl(
                MybatisH2Support.mapper(ds, RemoteMcpEndpointMapper.class),
                MybatisH2Support.mapper(ds, McpProjectMapper.class),
                crypto,
                mock(ConfigRevisionService.class),
                mock(RemoteMcpProbeService.class),
                mock(McpClient.class),
                events);
    }

    @Test
    void updateClearsNullableColumnsAndKeepsCipherWhenKeyBlank() {
        RemoteMcpEndpoint created = service.create(
                endpoint("any", "old-desc", "{\"X-Trace\":\"1\"}", "sk-plain"));
        String id = created.getId();

        RemoteMcpEndpoint update = endpoint(id, "", "", "");
        RemoteMcpEndpoint saved = service.update(update);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT description, headers, api_key FROM vast_cortex.vc_remote_mcp WHERE id = ?", id);
        // 置空列必须真的写 NULL，而非被 NOT_NULL 策略跳过留下旧值
        assertNull(row.get("DESCRIPTION"));
        assertNull(row.get("HEADERS"));
        // apiKey 留空 = 保留库内密文（AES/GCM 随机 IV，不可比对密文串，以解密回原文验证），领域侧回填明文
        assertEquals("sk-plain", crypto.decrypt((String) row.get("API_KEY")));
        assertEquals("sk-plain", saved.getApiKey());
    }

    @Test
    void descriptionOnlyUpdateDoesNotPublishConnectionChange() {
        RemoteMcpEndpoint created = service.create(
                endpoint("keep", "old-desc", "{\"X-Trace\":\"1\"}", "sk-plain"));
        RemoteMcpEndpoint update = endpoint(created.getId(), "new-desc", created.getHeaders(), "sk-plain");
        update.setName(created.getName());
        update.setEndpoint(created.getEndpoint());

        service.update(update);

        verify(events, never()).publishEvent(any());
    }

    @Test
    void renamePublishesPreviousName() {
        RemoteMcpEndpoint created = service.create(
                endpoint("keep", "desc", "{\"X-Trace\":\"1\"}", "sk-plain"));
        RemoteMcpEndpoint update = endpoint(created.getId(), created.getDescription(), created.getHeaders(), "sk-plain");
        update.setName("renamed");
        update.setEndpoint(created.getEndpoint());

        service.update(update);

        ArgumentCaptor<RemoteMcpChangedEvent> captor = ArgumentCaptor.forClass(RemoteMcpChangedEvent.class);
        verify(events).publishEvent(captor.capture());
        assertEquals(created.getName(), captor.getValue().getPreviousName());
        assertEquals("renamed", captor.getValue().getName());
    }

    @Test
    void requireEnabledByNameAcceptsSingleEnabledAndRejectsMissingOrAmbiguous() {
        RemoteMcpEndpoint created = service.create(endpoint("one", "", "", ""));
        RemoteMcpEndpoint found = service.requireEnabledByName(created.getName());
        assertEquals(created.getId(), found.getId());

        assertThrows(
                cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException.class,
                () -> service.requireEnabledByName("missing"));

        jdbc.update(
                "INSERT INTO vast_cortex.vc_remote_mcp (id, name, endpoint, protocol, status, timeout) VALUES (?,?,?,?,?,?)",
                "dup-a", created.getName(), "https://a", "http", "enabled", 15);
        jdbc.update(
                "INSERT INTO vast_cortex.vc_remote_mcp (id, name, endpoint, protocol, status, timeout) VALUES (?,?,?,?,?,?)",
                "dup-b", created.getName(), "https://b", "http", "enabled", 15);
        assertThrows(
                cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException.class,
                () -> service.requireEnabledByName(created.getName()));
    }

    private static RemoteMcpEndpoint endpoint(String id, String description, String headers, String apiKey) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setId(id);
        endpoint.setName("n-" + id);
        endpoint.setEndpoint("https://" + id);
        endpoint.setDescription(description);
        endpoint.setHeaders(headers);
        endpoint.setApiKey(apiKey);
        return endpoint;
    }
}
