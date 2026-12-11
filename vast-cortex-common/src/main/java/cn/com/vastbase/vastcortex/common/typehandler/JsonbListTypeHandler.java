package cn.com.vastbase.vastcortex.common.typehandler;

import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import com.fasterxml.jackson.core.type.TypeReference;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;

/**
 * {@code List<String>} ↔ JSON/JSONB 列绑定（persistence 设计 D5）。
 * <p>
 * 写：序列化为 JSON 文本后按 {@code setObject(Types.OTHER)} 绑定（同 {@link JsonbStringTypeHandler}，
 * PG jsonb 服务端接收 / H2 TEXT 测试列干净往返）；读：解析 JSON 文本，空白容错为空列表。
 * 实体侧须配 {@code @TableName(autoResultMap = true)} 才能在查询结果映射中生效。
 */
public class JsonbListTypeHandler extends BaseTypeHandler<List<String>> {

    private static final TypeReference<List<String>> TYPE = new TypeReference<>() {
    };

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<String> parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, JsonUtils.toJson(parameter), Types.OTHER);
    }

    @Override
    public List<String> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public List<String> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public List<String> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private static List<String> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<String> parsed = JsonUtils.fromJson(json, TYPE);
        return parsed == null ? List.of() : parsed;
    }
}
