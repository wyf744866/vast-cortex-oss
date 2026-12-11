package cn.com.vastbase.vastcortex.agent.typehandler;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

/**
 * {@link AgentDefinitionConfig} ↔ JSON/JSONB。
 * 只做 Jackson 往返和 {@code setObject(..., Types.OTHER)}，业务校验不在这里。
 * 不复用 Spring Boot 默认 mapper。未知字段由 {@code Builder} 的 {@code @JsonAnySetter} 拒绝。
 */
public class AgentDefinitionConfigTypeHandler extends BaseTypeHandler<AgentDefinitionConfig> {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();

    @Override
    public void setNonNullParameter(
            PreparedStatement ps, int i, AgentDefinitionConfig parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setObject(i, write(parameter), Types.OTHER);
    }

    @Override
    public AgentDefinitionConfig getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return read(rs.getString(columnName));
    }

    @Override
    public AgentDefinitionConfig getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return read(rs.getString(columnIndex));
    }

    @Override
    public AgentDefinitionConfig getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return read(cs.getString(columnIndex));
    }

    static String write(AgentDefinitionConfig config) {
        try {
            return MAPPER.writeValueAsString(config);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("failed to serialize agent config", e);
        }
    }

    /** 空串与 SQL NULL 都返回 null，由调用方决定定义缺省还是快照未绑定。 */
    static AgentDefinitionConfig read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, AgentDefinitionConfig.class);
        } catch (JsonProcessingException e) {
            VastCortexBadRequestException badRequest = findBadRequest(e);
            if (badRequest != null) {
                throw badRequest;
            }
            String message = e.getOriginalMessage();
            if (message == null || message.isBlank()) {
                message = "invalid config JSON";
            }
            throw new VastCortexBadRequestException(message);
        }
    }

    private static VastCortexBadRequestException findBadRequest(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof VastCortexBadRequestException badRequest) {
                return badRequest;
            }
            current = current.getCause();
        }
        return null;
    }
}
