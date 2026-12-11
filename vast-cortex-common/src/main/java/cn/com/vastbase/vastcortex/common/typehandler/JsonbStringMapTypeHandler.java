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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code Map<String,String>} ↔ JSON/JSONB 列绑定（与 {@link JsonbListTypeHandler} 同口径）。
 * 实体侧须 {@code @TableName(autoResultMap = true)}。
 */
public class JsonbStringMapTypeHandler extends BaseTypeHandler<Map<String, String>> {

    private static final TypeReference<Map<String, String>> TYPE = new TypeReference<>() {
    };

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, Map<String, String> parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, JsonUtils.toJson(parameter), Types.OTHER);
    }

    @Override
    public Map<String, String> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public Map<String, String> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public Map<String, String> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private static Map<String, String> parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        Map<String, String> parsed = JsonUtils.fromJson(json, TYPE);
        if (parsed == null || parsed.isEmpty()) {
            return null;
        }
        // 手工改库可能写入 null 值；滤掉以免下游 Map.copyOf NPE
        Map<String, String> cleaned = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : parsed.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            cleaned.put(entry.getKey(), entry.getValue());
        }
        if (cleaned.isEmpty()) {
            return null;
        }
        return Collections.unmodifiableMap(cleaned);
    }
}
