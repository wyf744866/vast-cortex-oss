package cn.com.vastbase.vastcortex.agent.session.history.mapper;

import cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMessage;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * vc_agent_message 表行访问。id 为 BIGSERIAL 自增（IdType.AUTO，insert 后回填）。
 */
public interface AgentSessionMessageMapper extends BaseMapper<AgentSessionMessage> {
}
