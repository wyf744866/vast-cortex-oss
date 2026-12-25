package cn.com.vastbase.vastcortex.agent.definition.service.impl;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionSnapshotService;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AgentDefinitionSnapshotServiceImpl implements AgentDefinitionSnapshotService {

    private final AgentDefinitionService definitionService;
    private final SystemModelService systemModelService;

    public AgentDefinitionSnapshotServiceImpl(
            AgentDefinitionService definitionService,
            SystemModelService systemModelService) {
        this.definitionService = definitionService;
        this.systemModelService = systemModelService;
    }

    @Override
    public AgentDefinitionConfig freezeFromConfig(AgentDefinitionConfig config) {
        String prompt = config.systemPrompt();
        if (prompt.isBlank()) {
            prompt = AgentDefinitionConstants.DEFAULT_SYS_PROMPT;
        }
        String modelId = resolveConcreteModelId(config);
        return new AgentDefinitionConfig.Builder()
                .systemPrompt(prompt)
                .modelId(modelId)
                .allSkills(config.allSkills())
                .skills(config.skills())
                .mcps(config.mcps())
                .builtins(config.builtins())
                .shell(config.shell())
                .knowledges(config.knowledges())
                .runtime(config.runtime())
                .sandbox(config.sandbox())
                .build();
    }

    @Override
    public AgentDefinitionConfig freezeFromDefinition(String agentId) {
        AgentDefinitionView view = definitionService.requireEnabled(agentId);
        return freezeFromConfig(view.config());
    }

    private String resolveConcreteModelId(AgentDefinitionConfig config) {
        if (!config.followSystemDefaultModel()) {
            String modelId = config.modelId().trim();
            if (modelId.isEmpty()) {
                throw new VastCortexBadRequestException("model id is blank");
            }
            return modelId;
        }
        Optional<ModelConfig> assigned = systemModelService.assigned(SystemModelAliases.DEFAULT);
        if (assigned.isEmpty()) {
            throw new VastCortexLLMUnavailableException();
        }
        String id = assigned.get().getId();
        if (id == null || id.isBlank()) {
            throw new VastCortexLLMUnavailableException();
        }
        return id.trim();
    }
}
