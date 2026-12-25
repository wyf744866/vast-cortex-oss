package cn.com.vastbase.vastcortex.agent.definition.service.impl;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.definition.dto.AgentDefinitionView;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionSpec;
import cn.com.vastbase.vastcortex.agent.definition.runtime.AgentRuntimeRegistry;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentDefinitionService;
import cn.com.vastbase.vastcortex.agent.definition.service.AgentKnowledgeValidator;
import cn.com.vastbase.vastcortex.agent.mcp.AgentMcpBinder;
import cn.com.vastbase.vastcortex.agent.sandbox.support.AgentSandboxWriteValidator;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.common.utils.ValueNormalize;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AgentDefinitionServiceImpl implements AgentDefinitionService {

    private final AgentDefinitionMapper mapper;
    private final ModelConfigService modelConfigService;
    private final OverlaySkillCatalog skillCatalog;
    private final AgentProperties agentProperties;
    private final AgentRuntimeRegistry agentRuntimeRegistry;
    private final RemoteMcpService remoteMcpService;
    private final AgentMcpBinder agentMcpBinder;
    private final AgentKnowledgeValidator knowledgeValidator;

    public AgentDefinitionServiceImpl(
            AgentDefinitionMapper mapper,
            ModelConfigService modelConfigService,
            OverlaySkillCatalog skillCatalog,
            AgentProperties agentProperties,
            AgentRuntimeRegistry agentRuntimeRegistry,
            RemoteMcpService remoteMcpService,
            AgentMcpBinder agentMcpBinder,
            AgentKnowledgeValidator knowledgeValidator) {
        this.mapper = mapper;
        this.modelConfigService = modelConfigService;
        this.skillCatalog = skillCatalog;
        this.agentProperties = agentProperties;
        this.agentRuntimeRegistry = agentRuntimeRegistry;
        this.remoteMcpService = remoteMcpService;
        this.agentMcpBinder = agentMcpBinder;
        this.knowledgeValidator = knowledgeValidator;
    }

    @Override
    public boolean hasAnyDefinition() {
        Long count = mapper.selectCount(Wrappers.<AgentDefinition>lambdaQuery());
        return count != null && count > 0;
    }

    @Override
    public List<AgentDefinitionView> listAll() {
        List<AgentDefinition> rows = mapper.selectList(Wrappers.<AgentDefinition>lambdaQuery()
                .orderByDesc(AgentDefinition::getUpdatedAt));
        return toViews(rows);
    }

    @Override
    public List<AgentDefinitionView> listEnabled() {
        List<AgentDefinition> rows = mapper.selectList(Wrappers.<AgentDefinition>lambdaQuery()
                .eq(AgentDefinition::getEnabled, true)
                .orderByDesc(AgentDefinition::getUpdatedAt));
        return toViews(rows);
    }

    @Override
    public Optional<AgentDefinitionView> findById(String agentId) {
        AgentDefinition row = mapper.selectById(AgentDefinitionSpec.normalizeAgentId(agentId));
        if (row == null) {
            return Optional.empty();
        }
        return Optional.of(toView(row));
    }

    @Override
    public AgentDefinitionView requireEnabled(String agentId) {
        AgentDefinitionView view = findById(agentId)
                .orElseThrow(() -> new VastCortexNotFoundException("agent not found: " + agentId));
        if (!view.enabled()) {
            throw new VastCortexBadRequestException("agent is disabled: " + agentId);
        }
        return view;
    }

    @Override
    @Transactional
    public AgentDefinitionView create(AgentDefinitionSpec spec, String actorUserId) {
        AgentDefinitionSpec normalized = spec.forCreate();
        AgentSandboxWriteValidator.validate(normalized.config(), agentProperties.getSandbox());
        validateConfigReferences(normalized.config());
        Instant now = Instant.now();
        AgentDefinition row = new AgentDefinition();
        row.setId(normalized.agentId());
        row.setName(normalized.name());
        row.setDescription(normalized.description());
        row.setEnabled(Boolean.TRUE.equals(normalized.enabled()));
        row.setConfigJson(normalized.config());
        row.setCreatedBy(ValueNormalize.blankToNullTrimmed(actorUserId));
        row.setUpdatedBy(ValueNormalize.blankToNullTrimmed(actorUserId));
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        try {
            mapper.insert(row);
        } catch (DuplicateKeyException e) {
            throw new VastCortexConflictException(
                    "agent_id already exists: " + normalized.agentId());
        }
        syncMcpsAfterCommit(normalized.agentId(), normalized.config().mcps());
        return toView(row);
    }

    @Override
    @Transactional
    public AgentDefinitionView update(AgentDefinitionSpec spec, String actorUserId) {
        AgentDefinitionSpec normalized = spec.forUpdate();
        AgentDefinition row = mapper.selectById(normalized.agentId());
        if (row == null) {
            throw new VastCortexNotFoundException("agent not found: " + normalized.agentId());
        }
        if (normalized.name() != null) {
            row.setName(normalized.name());
        }
        if (normalized.description() != null) {
            // forUpdate 用 "" 表示清空
            String description = normalized.description();
            row.setDescription(description.isEmpty() ? null : description);
        }
        if (normalized.enabled() != null) {
            row.setEnabled(normalized.enabled());
        }
        AgentDefinitionConfig nextConfig;
        if (normalized.config() != null) {
            nextConfig = normalized.config();
            AgentSandboxWriteValidator.validate(nextConfig, agentProperties.getSandbox());
        } else {
            nextConfig = storedConfig(row);
        }
        nextConfig.requireWithinLimits();
        boolean nextEnabled = normalized.enabled() == null
                ? Boolean.TRUE.equals(row.getEnabled())
                : normalized.enabled();
        // 停用跳过引用校验：失效模型/Skill 时仍须能止血
        if (nextEnabled) {
            validateConfigReferences(nextConfig);
        }
        row.setConfigJson(nextConfig);
        row.setUpdatedBy(ValueNormalize.blankToNullTrimmed(actorUserId));
        row.setUpdatedAt(Instant.now());
        mapper.updateById(row);
        agentRuntimeRegistry.reload(normalized.agentId());
        syncMcpsAfterCommit(normalized.agentId(), nextConfig.mcps());
        return toView(row);
    }

    @Override
    @Transactional
    public void delete(String agentId) {
        String id = AgentDefinitionSpec.normalizeAgentId(agentId);
        AgentDefinition row = mapper.selectById(id);
        if (row == null) {
            throw new VastCortexNotFoundException("agent not found: " + id);
        }
        mapper.deleteById(id);
        agentRuntimeRegistry.discard(id);
        syncMcpsAfterCommit(id, List.of());
    }

    @Override
    public void validateConfigReferences(AgentDefinitionConfig config) {
        if (!config.followSystemDefaultModel()) {
            requireEligibleChatModel(config.modelId());
        }
        if (!config.allSkills()) {
            Map<String, OverlaySkillCatalog.SkillView> byName =
                    skillCatalog.mapEffective(agentProperties.getDefaultTenantId());
            for (String skillName : config.skills()) {
                if (!byName.containsKey(skillName)) {
                    throw new VastCortexBadRequestException("unknown skill: " + skillName);
                }
            }
        }
        for (String mcpName : config.mcps()) {
            remoteMcpService.requireEnabledByName(mcpName);
        }
        knowledgeValidator.validate(config);
    }

    /**
     * 注册发生在事务提交之后，避免把 MCP 建连耗在数据库事务里。
     */
    private void syncMcpsAfterCommit(String agentId, List<String> mcps) {
        List<String> names = List.copyOf(mcps);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            agentMcpBinder.syncDefinition(agentId, names);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                agentMcpBinder.syncDefinition(agentId, names);
            }
        });
    }

    private void requireEligibleChatModel(String modelId) {
        Optional<ModelConfig> found = modelConfigService.findById(modelId);
        if (found.isEmpty()) {
            throw new VastCortexBadRequestException("model not found: " + modelId);
        }
        ModelConfig cfg = found.get();
        ModelType type = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        if (type != ModelType.CHAT || !cfg.isEnabled()) {
            throw new VastCortexBadRequestException("model must be enabled chat model: " + modelId);
        }
    }

    private List<AgentDefinitionView> toViews(List<AgentDefinition> rows) {
        List<AgentDefinitionView> out = new ArrayList<>(rows.size());
        for (AgentDefinition row : rows) {
            out.add(toView(row));
        }
        return out;
    }

    private static AgentDefinitionConfig storedConfig(AgentDefinition row) {
        AgentDefinitionConfig config = row.getConfigJson();
        if (config == null) {
            return AgentDefinitionConfig.defaults();
        }
        return config;
    }

    private AgentDefinitionView toView(AgentDefinition row) {
        AgentDefinitionConfig config = storedConfig(row);
        boolean enabled = row.getEnabled() != null && row.getEnabled();
        return new AgentDefinitionView(
                row.getId(),
                row.getName(),
                row.getDescription() == null ? "" : row.getDescription(),
                enabled,
                config,
                row.getCreatedBy(),
                row.getUpdatedBy(),
                ValueNormalize.toEpochMs(row.getCreatedAt()),
                ValueNormalize.toEpochMs(row.getUpdatedAt()));
    }
}
