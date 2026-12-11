package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;

import java.util.List;
import java.util.Optional;

/**
 * Agent 定义 CRUD 与校验。
 */
public interface AgentDefinitionService {

    List<AgentDefinitionView> listAll();

    List<AgentDefinitionView> listEnabled();

    Optional<AgentDefinitionView> findById(String agentId);

    AgentDefinitionView requireEnabled(String agentId);

    AgentDefinitionView create(AgentDefinitionSpec spec, String actorUserId);

    AgentDefinitionView update(AgentDefinitionSpec spec, String actorUserId);

    /** 删除定义、关掉运行时壳并清掉该定义的工作区。会话记录保留，但不能再续聊。 */
    void delete(String agentId);

    void validateConfigReferences(AgentDefinitionConfig config);

    /** 编排定义表是否已有任意行。 */
    boolean hasAnyDefinition();
}
