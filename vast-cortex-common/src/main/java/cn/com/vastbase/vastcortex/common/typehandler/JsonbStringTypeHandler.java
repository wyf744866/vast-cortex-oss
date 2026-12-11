package cn.com.vastbase.vastcortex.common.typehandler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/**
 * String ↔ JSON/JSONB 列的统一绑定（persistence 设计 D5）。
 * <p>
 * 统一 {@code setObject(i, value, Types.OTHER)}：
 * <ul>
 *   <li>PG（生产，含 Vastbase PG 兼容）：pgjdbc 以未定类型发送，服务端按 jsonb 接收，免 SQL 内 {@code ::jsonb} 强转；</li>
 *   <li>H2（单测）：测试建表惯例 JSONB→TEXT（见 agent 模块 h2-agentscope-init.sql），TEXT 列上干净往返。</li>
 * </ul>
 * 注意：H2 真 JSON/JSONB 列在绑定层无干净写法（实测仅 {@code ? FORMAT JSON} 干净，见
 * {@code JsonbBindingH2SpikeTest}）——测试建表请沿用 TEXT 惯例；手写 XML 语句若必须兼容真 JSON 列的
 * H2 测试，该语句用 databaseId 双写，不要指望本 TypeHandler。
 */
public class JsonbStringTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, parameter, Types.OTHER);
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return rs.getString(columnName);
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return rs.getString(columnIndex);
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return cs.getString(columnIndex);
    }
}
