package cn.com.vastbase.vastcortex.agent.definition.dto;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;

/**
 * Agent 定义展示对象（管理面 / 选择器）。
 */
public record AgentDefinitionView(
        String agentId,
        String name,
        String description,
        boolean enabled,
        AgentDefinitionConfig config,
        String createdBy,
        String updatedBy,
        long createdAtEpochMs,
        long updatedAtEpochMs) {
}
