package cn.com.vastbase.vastcortex.common.typehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * H2（MODE=PostgreSQL，2.3.232）**不支持** {@code ON CONFLICT}（连 PostgreSQL 兼容模式下也语法报错）。
 * <p>
 * 钉住这一事实，作为 persistence 设计 D3 的活依据：目标 VB（PG 兼容）的 ON CONFLICT 虽已探针通过
 * （2026-09-23），但单测引擎 H2 不支持——凡 H2 单测覆盖的 upsert 一律 Service 层 UPDATE-then-INSERT
 * （XML 无法像 Java 字符串那样按数据源拼接占位符）；ON CONFLICT 仅限单测不覆盖的真并发场景，
 * 且配 databaseId 双写。H2 升级若补上支持，本测试报警，届时可复议 upsert 策略。
 */
class H2OnConflictSupportTest {

    private String url;

    @BeforeEach
    void setUp() throws SQLException {
        url = "jdbc:h2:mem:upsert_h2_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
            st.execute("CREATE TABLE vast_cortex.upsert_probe (k VARCHAR(64) PRIMARY KEY, v VARCHAR(64))");
            st.execute("INSERT INTO vast_cortex.upsert_probe (k, v) VALUES ('k1', 'v1')");
        }
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, "sa", "");
    }

    @Test
    void h2RejectsOnConflict() throws Exception {
        try (Connection c = open()) {
            SQLException doNothing = assertThrows(SQLException.class, () ->
                    c.createStatement().executeUpdate(
                            "INSERT INTO vast_cortex.upsert_probe (k, v) VALUES ('k1', 'v2') ON CONFLICT (k) DO NOTHING"));
            assertTrue(doNothing.getMessage().contains("Syntax error"));

            SQLException doUpdate = assertThrows(SQLException.class, () ->
                    c.createStatement().executeUpdate(
                            "INSERT INTO vast_cortex.upsert_probe (k, v) VALUES ('k1', 'v3') ON CONFLICT (k) DO UPDATE SET v = EXCLUDED.v"));
            assertTrue(doUpdate.getMessage().contains("Syntax error"));
        }
    }
}
