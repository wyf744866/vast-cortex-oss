package cn.com.vastbase.vastcortex.agent.skill.load;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.session.scenario.ScenarioSkillResolver;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import cn.com.vastbase.vastcortex.agent.skill.catalog.SkillMetadata;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.ToolGroup;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 激活 {@link io.agentscope.core.tool.SkillToolGroup}，使组内工具（含 {@code search_*} /
 * 业务 requiredTools）可执行。
 * <p>
 * Harness 版 {@code load_skill_through_path} 不会走 AgentScope {@code SkillBox} 的激活逻辑；
 * 本类补齐两处状态：
 * <ul>
 *   <li>Toolkit 的 group {@code isActive}</li>
 *   <li>会话 {@link AgentState} 的 {@code ToolContext.activatedGroups}——
 *       {@code ReActAgent} 每轮 {@code getToolSchemas(activatedGroups)} 真正看的是这份名单</li>
 * </ul>
 * <p>
 * Skill 目录按站点 {@link AgentProperties#getDefaultTenantId()} 解析，与 AgentState 槽位租户
 * 解耦——与 {@code AgentSnapshotContextApplier} / 工具收窄一致。
 * 调用方须传入可解析到 {@link AgentState} 的 {@code agent}/{@code ctx}；无 state 时只改 Toolkit
 * 标志并打 warn，生产路径由 {@link SkillLoadPipeline} 预先保证 state 就绪。
 */
@Component
public class SkillToolGroupActivation {

    private static final Logger log = LoggerFactory.getLogger(SkillToolGroupActivation.class);

    private final OverlaySkillCatalog skillCatalog;
    private final AgentProperties agentProperties;
    private final KnowledgeQaScopeService knowledgeQaScopeService;

    public SkillToolGroupActivation(
            OverlaySkillCatalog skillCatalog,
            AgentProperties agentProperties,
            KnowledgeQaScopeService knowledgeQaScopeService) {
        this.skillCatalog = skillCatalog;
        this.agentProperties = agentProperties;
        this.knowledgeQaScopeService = knowledgeQaScopeService;
    }

    /**
     * {@code load_skill_through_path} 成功后：校验 {@link SkillFilter} 与绑定元数据，再激活绑定组。
     */
    public void activateAfterSkillLoad(Toolkit toolkit, RuntimeContext ctx, Agent agent, String skillId) {
        if (toolkit == null || skillId == null || skillId.isBlank()) {
            return;
        }
        String skillName = resolveSkillName(skillCatalog.bundled(), skillCatalog.runtime(), skillId);
        if (skillName == null) {
            return;
        }
        SkillFilter filter = null;
        if (ctx != null) {
            filter = ctx.get(SkillFilter.class);
        }
        if (filter != null && !filter.isAllowed(skillName)) {
            log.debug("Skip skill tool group activation: skill {} blocked by SkillFilter", skillName);
            return;
        }
        String catalogTenant = agentProperties.getDefaultTenantId();
        OverlaySkillCatalog.SkillView view = skillCatalog.getEffective(skillName, catalogTenant);
        if (view == null || !view.enabled()) {
            return;
        }
        // 测一测 knowledge-qa：在 hasBindings 判断之前写入生效范围语料组（knowledge-qa 本身可能无声明语料）
        activateProbeKnowledgeQaScope(toolkit, skillName, agent, ctx);
        boolean hasBindings = !SkillMetadata.knowledgeCorpora(view.metadata()).isEmpty()
                || !SkillMetadata.requiredTools(view.metadata()).isEmpty();
        if (!hasBindings) {
            return;
        }
        activateForSkillName(toolkit, skillName, agent, ctx);
    }

    private void activateProbeKnowledgeQaScope(
            Toolkit toolkit, String skillName, Agent agent, RuntimeContext ctx) {
        if (!ScenarioSkillResolver.SKILL_KNOWLEDGE_QA.equals(skillName)) {
            return;
        }
        if (ctx != null && ctx.get(AgentKnowledgeScope.class) != null) {
            // 编排路径：knowledge.qa 不影响编排会话
            return;
        }
        List<String> groups = new ArrayList<>();
        for (String key : knowledgeQaScopeService.resolveEffectiveKeys()) {
            groups.add(CorpusToolConstants.corpusGroupName(key));
        }
        if (groups.isEmpty()) {
            return;
        }
        if (toolkit != null) {
            List<String> toActivate = new ArrayList<>();
            for (String groupName : groups) {
                ToolGroup group = toolkit.getToolGroup(groupName);
                if (group != null && !group.isActive()) {
                    toActivate.add(groupName);
                }
            }
            if (!toActivate.isEmpty()) {
                toolkit.updateToolGroups(toActivate, true);
            }
        }
        AgentState state = RuntimeContext.resolveAgentState(ctx, agent);
        if (state == null || state.getToolContext() == null) {
            log.warn("Probe knowledge-qa scope activation skipped: no AgentState");
            return;
        }
        state.getToolContext().addActivatedGroups(groups);
        log.debug("Probe knowledge-qa activatedGroups += {}", groups);
    }

    /**
     * 激活 Skill 绑定工具组：写 Toolkit 标志，并在可解析到 {@link AgentState} 时写入会话
     * {@code activatedGroups}（ReAct 工具面真正依赖后者）。
     */
    public void activateForSkillName(
            Toolkit toolkit, String skillName, Agent agent, RuntimeContext ctx) {
        if (toolkit == null || skillName == null || skillName.isBlank()) {
            return;
        }
        List<String> boundGroups = toolkit.findSkillToolGroupsByActivateOnSkill(skillName.trim());
        if (boundGroups.isEmpty()) {
            return;
        }
        List<String> toActivateOnToolkit = new ArrayList<>();
        for (String groupName : boundGroups) {
            ToolGroup group = toolkit.getToolGroup(groupName);
            if (group != null && !group.isActive()) {
                toActivateOnToolkit.add(groupName);
            }
        }
        if (!toActivateOnToolkit.isEmpty()) {
            toolkit.updateToolGroups(toActivateOnToolkit, true);
            log.info("Activated skill tool groups {} for skill {}", toActivateOnToolkit, skillName);
        }
        AgentState state = RuntimeContext.resolveAgentState(ctx, agent);
        if (state == null) {
            log.warn(
                    "Skill tool group activation skipped session activatedGroups: no AgentState for skill {}",
                    skillName);
            return;
        }
        state.getToolContext().addActivatedGroups(boundGroups);
        log.debug(
                "Session activatedGroups += {} for skill {} (now={})",
                boundGroups,
                skillName,
                state.getToolContext().getActivatedGroups());
    }

    private static String resolveSkillName(
            AgentSkillRepository bundled, AgentSkillRepository runtime, String skillId) {
        if (skillId == null || skillId.isBlank()) {
            return null;
        }
        String trimmed = skillId.trim();
        String fromBundled = matchSkillName(bundled, trimmed);
        if (fromBundled != null) {
            return fromBundled;
        }
        String fromRuntime = matchSkillName(runtime, trimmed);
        if (fromRuntime != null) {
            return fromRuntime;
        }
        return trimmed;
    }

    private static String matchSkillName(AgentSkillRepository repository, String skillId) {
        if (repository == null) {
            return null;
        }
        List<AgentSkill> skills = repository.getAllSkills();
        if (skills == null) {
            return null;
        }
        for (AgentSkill skill : skills) {
            if (skill == null) {
                continue;
            }
            if (skillId.equals(skill.getSkillId()) || skillId.equals(skill.getName())) {
                return skill.getName();
            }
        }
        return null;
    }
}
