package cn.com.vastbase.vastcortex.common.typehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * H2（MODE=PostgreSQL）JSON 绑定行为定案（原 spike，2026-09-23 实测后固化为断言）。
 * <p>
 * 结论：
 * <ul>
 *   <li>TEXT 列（测试建表惯例，JSONB→TEXT）：{@code setString} 与 {@code setObject(OTHER)} 均干净——
 *       {@link JsonbStringTypeHandler} 采用后者（PG jsonb 生产路径同表达式）；</li>
 *   <li>真 JSON/JSONB 列：绑定层全部双重编码，仅 {@code ? FORMAT JSON} 干净，{@code CAST(? AS JSON)} 亦不行——
 *       若测试必须用真 JSON 列，走 XML databaseId 双写。</li>
 * </ul>
 * H2 升级若改变上述行为，本测试会报警，届时需复核 TypeHandler 策略。
 */
class JsonbBindingH2SpikeTest {

    private static final String JSON = "{\"a\":1,\"b\":\"x\"}";
    private static final String DOUBLE_ENCODED = "\"" + JSON.replace("\"", "\\\"") + "\"";

    private String url;

    @BeforeEach
    void setUp() throws SQLException {
        url = "jdbc:h2:mem:jsonb_spike_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1";
        try (Connection c = open(); Statement st = c.createStatement()) {
            st.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
            st.execute("CREATE TABLE vast_cortex.spike_text (id INT PRIMARY KEY, payload TEXT)");
            st.execute("CREATE TABLE vast_cortex.spike_json (id INT PRIMARY KEY, payload JSON)");
        }
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, "sa", "");
    }

    @Test
    void textColumnRoundTripsCleanViaTypeHandlerStrategy() throws Exception {
        assertEquals(JSON, insertAndReadBack("spike_text", "?", ps -> ps.setObject(2, JSON, Types.OTHER)));
    }

    @Test
    void textColumnAlsoCleanViaPlainSetString() throws Exception {
        assertEquals(JSON, insertAndReadBack("spike_text", "?", ps -> ps.setString(2, JSON)));
    }

    @Test
    void realJsonColumnDoubleEncodesOnBindingLayer() throws Exception {
        // Types.OTHER 在 H2 真 JSON 列同样双重编码——TypeHandler 不适用于该形态
        assertEquals(DOUBLE_ENCODED, insertAndReadBack("spike_json", "?", ps -> ps.setObject(2, JSON, Types.OTHER)));
        assertEquals(DOUBLE_ENCODED, insertAndReadBack("spike_json", "?", ps -> ps.setString(2, JSON)));
    }

    @Test
    void realJsonColumnOnlyFormatJsonWritesClean() throws Exception {
        assertEquals(JSON, insertAndReadBack("spike_json", "? FORMAT JSON", ps -> ps.setString(2, JSON)));
    }

    @FunctionalInterface
    private interface Binder {
        void bind(PreparedStatement ps) throws SQLException;
    }

    private String insertAndReadBack(String table, String placeholder, Binder binder) throws SQLException {
        try (Connection c = open()) {
            int id = (int) (System.nanoTime() & 0x7fffffff);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO vast_cortex." + table + " (id, payload) VALUES (?, " + placeholder + ")")) {
                ps.setInt(1, id);
                binder.bind(ps);
                ps.executeUpdate();
            }
            try (PreparedStatement q = c.prepareStatement(
                    "SELECT payload FROM vast_cortex." + table + " WHERE id = ?")) {
                q.setInt(1, id);
                try (ResultSet rs = q.executeQuery()) {
                    rs.next();
                    return rs.getString(1);
                }
            }
        }
    }
}
