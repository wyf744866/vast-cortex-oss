package cn.com.vastbase.vastcortex.agent.session.history.mapper;

import cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMeta;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;

/**
 * vc_agent_session 表行访问（复合主键，全部走 Wrapper）。幂等插入与淘汰编排在 Service。
 */
public interface AgentSessionMetaMapper extends BaseMapper<AgentSessionMeta> {
}
