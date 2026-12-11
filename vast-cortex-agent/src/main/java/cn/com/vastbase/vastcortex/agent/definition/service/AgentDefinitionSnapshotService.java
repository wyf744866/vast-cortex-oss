package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;

/**
 * 把定义配置冻成会话快照：补上默认提示词，把空 modelId 解析成当时的具体模型。
 * 快照与定义是同一个 {@link AgentDefinitionConfig}，由列上的 TypeHandler 读写。
 */
public interface AgentDefinitionSnapshotService {

    AgentDefinitionConfig freezeFromConfig(AgentDefinitionConfig config);

    AgentDefinitionConfig freezeFromDefinition(String agentId);
}
