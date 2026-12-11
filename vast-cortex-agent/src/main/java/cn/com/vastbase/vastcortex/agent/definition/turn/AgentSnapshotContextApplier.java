package cn.com.vastbase.vastcortex.agent.definition.turn;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.context.AgentMcpScope;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentKnowledges;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRunProfile;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 将编排快照（{@link AgentDefinitionConfig}）写入 {@link RuntimeContext}
 * （模型选择、SkillFilter、AgentRunProfile），供对话页选用 Agent 时使用。
 * <p>
 * Skill 目录按站点 {@link AgentProperties#getDefaultTenantId()} 解析，与 AgentState
 * 槽位租户解耦——编排定义里的 runtime Skill 与管理面校验口径一致。
 */
@Component
public class AgentSnapshotContextApplier {

    private final OverlaySkillCatalog skillCatalog;
    private final AgentProperties agentProperties;

    public AgentSnapshotContextApplier(OverlaySkillCatalog skillCatalog, AgentProperties agentProperties) {
        this.skillCatalog = skillCatalog;
        this.agentProperties = agentProperties;
    }

    /**
     * @param agentStateTenantId AgentState 槽位租户；Skill 目录不使用此值
     */
    public RuntimeContext apply(
            RuntimeContext base, AgentDefinitionConfig snapshot, String agentStateTenantId) {
        if (base == null) {
            throw new IllegalArgumentException("base RuntimeContext is required");
        }
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot is required");
        }
        ChatModelSelection selection = new ChatModelSelection(snapshot.modelId());
        SkillFilter skillFilter = resolveSkillFilter(snapshot);
        AgentRunProfile profile = new AgentRunProfile(snapshot);
        AgentKnowledges knowledges = snapshot.knowledges();
        AgentKnowledgeScope knowledgeScope = new AgentKnowledgeScope(
                knowledges.local(), knowledges.remote());
        return RuntimeContext.builder(base)
                .put(ChatModelSelection.class, selection)
                .put(SkillFilter.class, skillFilter)
                .put(AgentRunProfile.class, profile)
                .put(AgentMcpScope.class, new AgentMcpScope(snapshot.mcps()))
                .put(AgentKnowledgeScope.class, knowledgeScope)
                .build();
    }

    public SkillFilter resolveSkillFilter(AgentDefinitionConfig snapshot) {
        if (snapshot.allSkills()) {
            return SkillFilter.all();
        }
        List<String> names = snapshot.skills();
        if (names.isEmpty()) {
            return SkillFilter.none();
        }
        String catalogTenant = agentProperties.getDefaultTenantId();
        Map<String, OverlaySkillCatalog.SkillView> byName = skillCatalog.mapEffective(catalogTenant);
        Set<String> allowed = new HashSet<>();
        for (String name : names) {
            OverlaySkillCatalog.SkillView view = byName.get(name);
            if (view == null) {
                continue;
            }
            if (!view.enabled()) {
                continue;
            }
            allowed.add(view.name());
        }
        if (allowed.isEmpty()) {
            return SkillFilter.none();
        }
        List<String> ordered = new ArrayList<>(allowed);
        return SkillFilter.only(ordered.toArray(new String[0]));
    }
}
