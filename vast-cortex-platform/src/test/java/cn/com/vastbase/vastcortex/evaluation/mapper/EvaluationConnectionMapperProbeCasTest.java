package cn.com.vastbase.vastcortex.evaluation.mapper;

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
class EvaluationConnectionMapperProbeCasTest {

    private JdbcTemplate jdbc;
    private EvaluationConnectionMapper mapper;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:eval_probe_cas_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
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
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        mapper = MybatisH2Support.mapper(ds, EvaluationConnectionMapper.class);
    }

    @Test
    void updateProbeCasBindsEnumStatusWithoutReflectingEnumNameField() {
        Instant updatedAt = Instant.parse("2024-01-01T00:00:00Z");
        Instant probedAt = Instant.parse("2024-01-01T01:00:00Z");
        jdbc.update("""
                INSERT INTO vast_cortex.vc_evaluation
                (id, name, type, base_url, probe_status, probe_failures, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, "e1", "n1", "langfuse", "http://x", "UNPROBED", 0,
                java.sql.Timestamp.from(updatedAt));

        ProbeWriteDecision decision = new ProbeWriteDecision(
                ProbeStatus.UNREACHABLE, 1, "timeout", null, probedAt, null, true);
        int rows = mapper.updateProbeCas("e1", 0, updatedAt, decision);

        assertEquals(1, rows);
        assertEquals("UNREACHABLE", jdbc.queryForObject(
                "SELECT probe_status FROM vast_cortex.vc_evaluation WHERE id = ?",
                String.class, "e1"));
        assertEquals(1, jdbc.queryForObject(
                "SELECT probe_failures FROM vast_cortex.vc_evaluation WHERE id = ?",
                Integer.class, "e1"));
    }
}
