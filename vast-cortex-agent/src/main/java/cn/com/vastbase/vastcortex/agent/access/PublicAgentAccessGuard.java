package cn.com.vastbase.vastcortex.agent.access;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import org.springframework.stereotype.Component;

/**
 * 对外可调用范围：拒绝测一测保留 id、不存在与已禁用的编排定义。
 */
@Component
public class PublicAgentAccessGuard {

    private final AgentDefinitionService definitionService;

    public PublicAgentAccessGuard(AgentDefinitionService definitionService) {
        this.definitionService = definitionService;
    }

    /**
     * @return 已启用定义视图
     * @throws VastCortexNotFoundException 不存在或为测一测保留 id
     * @throws VastCortexBadRequestException 已禁用
     */
    public AgentDefinitionView requireCallable(String agentId) {
        String id = AgentDefinitionSpec.normalizeAgentId(agentId);
        if (AgentDefinitionConstants.PROBE_AGENT_ID.equals(id)) {
            throw new VastCortexNotFoundException("agent not found: " + id);
        }
        return definitionService.requireEnabled(id);
    }
}
