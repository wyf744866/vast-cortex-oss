package cn.com.vastbase.vastcortex.agent.typehandler;

import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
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
 * {@code List<AgentToolStepSnapshot>} ↔ JSON/JSONB 列（vc_agent_message.tool_steps）。
 * 绑定策略同 {@code JsonbStringTypeHandler}（{@code setObject(Types.OTHER)}：PG jsonb 服务端接收 /
 * H2 TEXT 测试列干净往返）；读回空白容错为空列表。
 * 实体侧须配 {@code @TableName(autoResultMap = true)}。
 */
public class AgentToolStepListTypeHandler extends BaseTypeHandler<List<AgentToolStepSnapshot>> {

    private static final TypeReference<List<AgentToolStepSnapshot>> TYPE = new TypeReference<>() {
    };

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i,
                                    List<AgentToolStepSnapshot> parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, JsonUtils.toJson(parameter == null ? List.of() : parameter), Types.OTHER);
    }

    @Override
    public List<AgentToolStepSnapshot> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parse(rs.getString(columnName));
    }

    @Override
    public List<AgentToolStepSnapshot> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parse(rs.getString(columnIndex));
    }

    @Override
    public List<AgentToolStepSnapshot> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parse(cs.getString(columnIndex));
    }

    private static List<AgentToolStepSnapshot> parse(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        List<AgentToolStepSnapshot> parsed = JsonUtils.fromJson(json, TYPE);
        return parsed == null ? List.of() : parsed;
    }
}
