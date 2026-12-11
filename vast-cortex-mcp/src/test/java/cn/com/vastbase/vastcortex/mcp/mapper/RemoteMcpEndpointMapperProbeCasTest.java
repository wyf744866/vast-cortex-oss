package cn.com.vastbase.vastcortex.mcp.mapper;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 钉住 updateProbeCas：须 {@code #{d.status}}（EnumTypeHandler），禁止 {@code #{d.status.name}}
 * （OGNL 反射 Enum 私有字段，JDK 17+ InaccessibleObjectException）。
 */
class RemoteMcpEndpointMapperProbeCasTest {

    private JdbcTemplate jdbc;
    private RemoteMcpEndpointMapper mapper;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:mcp_probe_cas_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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
        mapper = MybatisH2Support.mapper(ds, RemoteMcpEndpointMapper.class);
    }

    @Test
    void updateProbeCasBindsEnumStatusWithoutReflectingEnumNameField() {
        Instant updatedAt = Instant.parse("2024-01-01T00:00:00Z");
        Instant probedAt = Instant.parse("2024-01-01T01:00:00Z");
        jdbc.update("""
                INSERT INTO vast_cortex.vc_remote_mcp
                (id, name, endpoint, protocol, status, timeout, probe_status, probe_failures, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, "m1", "n1", "https://x", "sse", "enabled", 30, "UNPROBED", 0,
                java.sql.Timestamp.from(updatedAt));

        ProbeWriteDecision decision = new ProbeWriteDecision(
                ProbeStatus.AUTH_FAILED, 2, "HTTP 401", null, probedAt, null, true);
        int rows = mapper.updateProbeCas("m1", 0, updatedAt, decision);

        assertEquals(1, rows);
        assertEquals("AUTH_FAILED", jdbc.queryForObject(
                "SELECT probe_status FROM vast_cortex.vc_remote_mcp WHERE id = ?",
                String.class, "m1"));
        assertEquals(2, jdbc.queryForObject(
                "SELECT probe_failures FROM vast_cortex.vc_remote_mcp WHERE id = ?",
                Integer.class, "m1"));
    }
}
