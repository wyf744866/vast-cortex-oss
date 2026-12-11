package cn.com.vastbase.vastcortex.rag.remote.mapper;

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
 * 钉住 updateProbeCas 参数绑定：禁止 #{d.status.name}（OGNL 反射 Enum 私有字段，
 * JDK 17+ 抛 InaccessibleObjectException）。须走 EnumTypeHandler（#{d.status}）。
 */
class RemoteKnowledgeConnectionMapperProbeCasTest {

    private JdbcTemplate jdbc;
    private RemoteKnowledgeConnectionMapper mapper;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:kb_probe_cas_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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
        mapper = MybatisH2Support.mapper(ds, RemoteKnowledgeConnectionMapper.class);
    }

    @Test
    void updateProbeCasBindsEnumStatusWithoutReflectingEnumNameField() {
        Instant updatedAt = Instant.parse("2024-01-01T00:00:00Z");
        Instant probedAt = Instant.parse("2024-01-01T01:00:00Z");
        jdbc.update("""
                INSERT INTO vast_cortex.vc_remote_knowledge
                (id, name, type, base_url, probe_status, probe_failures, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, "k1", "n1", "RAGFLOW", "http://x", "UNPROBED", 0, java.sql.Timestamp.from(updatedAt));

        ProbeWriteDecision decision = new ProbeWriteDecision(
                ProbeStatus.OK, 0, null, "{\"total\":1}", probedAt, probedAt, true);
        int rows = mapper.updateProbeCas("k1", 0, updatedAt, decision);

        assertEquals(1, rows);
        assertEquals("OK", jdbc.queryForObject(
                "SELECT probe_status FROM vast_cortex.vc_remote_knowledge WHERE id = ?",
                String.class, "k1"));
        assertEquals(0, jdbc.queryForObject(
                "SELECT probe_failures FROM vast_cortex.vc_remote_knowledge WHERE id = ?",
                Integer.class, "k1"));
    }
}
