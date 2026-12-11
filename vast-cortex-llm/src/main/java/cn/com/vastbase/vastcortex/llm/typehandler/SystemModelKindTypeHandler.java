package cn.com.vastbase.vastcortex.llm.typehandler;

import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/**
 * {@link SystemModelKind} ↔ {@code vc_system_model.kind}（VARCHAR，域由 CHECK 约束保证）。
 * 实体侧须配 {@code @TableName(autoResultMap = true)} 才能在查询结果映射中生效。
 */
public class SystemModelKindTypeHandler extends BaseTypeHandler<SystemModelKind> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, SystemModelKind parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, parameter.value(), Types.OTHER);
    }

    @Override
    public SystemModelKind getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return fromValue(rs.getString(columnName));
    }

    @Override
    public SystemModelKind getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return fromValue(rs.getString(columnIndex));
    }

    @Override
    public SystemModelKind getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return fromValue(cs.getString(columnIndex));
    }

    private static SystemModelKind fromValue(String value) {
        return value == null ? null : SystemModelKind.fromValue(value);
    }
}
