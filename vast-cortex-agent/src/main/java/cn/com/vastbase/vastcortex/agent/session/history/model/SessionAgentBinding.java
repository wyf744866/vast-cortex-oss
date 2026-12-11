package cn.com.vastbase.vastcortex.agent.session.history.model;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;

/**
 * 控制台会话的编排 Agent 绑定。字段均为 null 表示未绑定。
 */
public record SessionAgentBinding(String agentId, AgentDefinitionConfig configSnapshot) {

    public boolean bound() {
        return agentId != null && !agentId.isBlank()
                && configSnapshot != null && !configSnapshot.modelId().isBlank();
    }
}
