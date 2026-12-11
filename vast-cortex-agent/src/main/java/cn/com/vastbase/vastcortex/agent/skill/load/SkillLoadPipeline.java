package cn.com.vastbase.vastcortex.agent.skill.load;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.SessionAgentStateSlots;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.AssistantMessage;
import io.agentscope.core.message.ContentBlock;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.skill.AgentSkill;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.AgentSkillRepository;
import io.agentscope.core.skill.util.MarkdownSkillParser;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.SkillToolGroup;
import io.agentscope.core.tool.ToolGroup;
import io.agentscope.core.tool.ToolResultMessageBuilder;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.skill.runtime.SkillLoadTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Skill 加载统一管线：校验 → 写会话 {@code activatedGroups} → 注入等价
 * {@code load_skill_through_path} 成功结果。模型工具路径与平台触发共用激活段。
 */
@Component
public class SkillLoadPipeline {

    private static final Logger log = LoggerFactory.getLogger(SkillLoadPipeline.class);

    /** 单 Skill 注入上下文的正文上限。 */
    private static final int SKILL_CONTENT_MAX_CHARS = 12_000;

    private static final String SKILL_MD_PATH = "SKILL.md";

    private static final String CONTENT_FENCE = "````";

    private static final String PLATFORM_LOAD_CALL_ID_PREFIX = "platform-load-";

    private static final String DEFAULT_AGENT_NAME = "agent";

    /** 与 Harness {@code load_skill_through_path} 成功文案对齐，供去重扫描。 */
    private static final String LOADED_SKILL_MARKER_PREFIX = "Successfully loaded skill: ";

    private static final String SKILL_ID_ARG = "skillId";

    private static final String PATH_ARG = "path";

    private final OverlaySkillCatalog skillCatalog;
    private final AgentProperties agentProperties;
    private final SkillToolGroupActivation skillToolGroupActivation;

    public SkillLoadPipeline(
            OverlaySkillCatalog skillCatalog,
            AgentProperties agentProperties,
            SkillToolGroupActivation skillToolGroupActivation) {
        this.skillCatalog = Objects.requireNonNull(skillCatalog, "skillCatalog");
        this.agentProperties = Objects.requireNonNull(agentProperties, "agentProperties");
        this.skillToolGroupActivation =
                Objects.requireNonNull(skillToolGroupActivation, "skillToolGroupActivation");
    }

    /**
     * 对给定 Skill 名执行统一加载。无会话 {@link AgentState} 时失败（不静默只改 Toolkit）。
     *
     * @return 带 {@code agentState} 的上下文；无需 load 时返回原 ctx
     */
    public RuntimeContext loadSkills(
            Agent agent, Toolkit toolkit, RuntimeContext ctx, List<String> skillNames) {
        if (skillNames == null || skillNames.isEmpty()) {
            return ctxOrEmpty(ctx);
        }
        RuntimeContext workingCtx = SessionAgentStateSlots.bind(agent, ctx);
        AgentState state = workingCtx.getAgentState();
        boolean mutated = false;
        String agentName = agent == null ? DEFAULT_AGENT_NAME : agent.getName();
        for (String skillName : skillNames) {
            if (skillName == null || skillName.isBlank()) {
                continue;
            }
            if (!isAllowed(workingCtx, skillName)) {
                continue;
            }
            AgentSkill skill = findSkill(skillName);
            if (skill == null) {
                log.warn("Skill load pipeline skipped: skill not found name={}", skillName);
                continue;
            }
            List<String> boundGroups = boundGroups(toolkit, skillName);
            boolean alreadyVisible = containsAllGroups(state, boundGroups);
            skillToolGroupActivation.activateForSkillName(toolkit, skillName, agent, workingCtx);
            if (alreadyVisible) {
                continue;
            }
            mutated = true;
            if (!boundGroups.isEmpty()) {
                injectLoadSkillResult(state, agentName, skill);
            }
        }
        if (mutated) {
            SessionAgentStateSlots.persist(agent, workingCtx);
        }
        return workingCtx;
    }

    /**
     * 从会话 {@code activatedGroups} 反查已 load 的 Skill 名（SkillBox active 语义）。
     */
    public List<String> loadedSkillNames(Toolkit toolkit, AgentState state) {
        if (toolkit == null || state == null || state.getToolContext() == null) {
            return List.of();
        }
        List<String> activated = state.getToolContext().getActivatedGroups();
        if (activated == null || activated.isEmpty()) {
            return List.of();
        }
        Set<String> skillNames = new LinkedHashSet<>();
        for (String groupName : activated) {
            if (groupName == null || groupName.isBlank()) {
                continue;
            }
            ToolGroup group = toolkit.getToolGroup(groupName);
            if (!(group instanceof SkillToolGroup skillGroup)) {
                continue;
            }
            String skillName = skillGroup.getActivateOnSkill();
            if (skillName == null || skillName.isBlank()) {
                continue;
            }
            String trimmed = skillName.trim();
            if (skillNames.contains(trimmed)) {
                continue;
            }
            List<String> bound = boundGroups(toolkit, trimmed);
            if (bound.isEmpty()) {
                continue;
            }
            if (containsAllGroups(state, bound)) {
                skillNames.add(trimmed);
            }
        }
        return List.copyOf(skillNames);
    }

    private void injectLoadSkillResult(AgentState state, String agentName, AgentSkill skill) {
        if (state == null || skill == null) {
            return;
        }
        String skillId = resolveSkillId(skill);
        if (alreadyInjected(state, skillId)) {
            return;
        }
        String callId = PLATFORM_LOAD_CALL_ID_PREFIX + UUID.randomUUID();
        ToolUseBlock use = new ToolUseBlock(
                callId,
                SkillLoadTool.TOOL_NAME,
                Map.of(SKILL_ID_ARG, skillId, PATH_ARG, SKILL_MD_PATH));
        Msg assistant = AssistantMessage.builder()
                .name(agentName)
                .content(use)
                .build();
        String body = formatSkillLoadResult(skill);
        ToolResultBlock result = ToolResultBlock.text(body);
        Msg toolMsg = ToolResultMessageBuilder.buildToolResultMsg(result, use, agentName);
        state.contextMutable().add(assistant);
        state.contextMutable().add(toolMsg);
    }

    private static boolean alreadyInjected(AgentState state, String skillId) {
        String marker = LOADED_SKILL_MARKER_PREFIX + skillId;
        List<Msg> context = state.getContext();
        if (context == null || context.isEmpty()) {
            return false;
        }
        for (Msg msg : context) {
            if (msg == null || msg.getContent() == null) {
                continue;
            }
            for (ContentBlock block : msg.getContent()) {
                if (block instanceof ToolResultBlock result) {
                    if (outputContains(result, marker)) {
                        return true;
                    }
                }
                if (block instanceof TextBlock textBlock) {
                    String text = textBlock.getText();
                    if (text != null && text.contains(marker)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean outputContains(ToolResultBlock result, String marker) {
        if (result == null || result.getOutput() == null) {
            return false;
        }
        for (ContentBlock output : result.getOutput()) {
            if (!(output instanceof TextBlock textBlock)) {
                continue;
            }
            String text = textBlock.getText();
            if (text != null && text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private String formatSkillLoadResult(AgentSkill skill) {
        String skillId = resolveSkillId(skill);
        String rawContent = skill.getSkillContent();
        if (rawContent == null) {
            rawContent = "";
        }
        rawContent = truncate(rawContent, SKILL_CONTENT_MAX_CHARS);
        String fullMarkdown = MarkdownSkillParser.generate(skill.getMetadata(), rawContent);
        String description = skill.getDescription() == null ? "" : skill.getDescription();
        String source = skill.getSource() == null ? "" : skill.getSource();
        StringBuilder sb = new StringBuilder();
        sb.append(LOADED_SKILL_MARKER_PREFIX).append(skillId).append("\n\n");
        sb.append("Name: ").append(skill.getName()).append("\n");
        sb.append("Description: ").append(description).append("\n");
        sb.append("Source: ").append(source).append("\n");
        sb.append("\nContent (").append(SKILL_MD_PATH).append("):\n");
        sb.append(CONTENT_FENCE).append("markdown\n");
        sb.append(fullMarkdown);
        if (!fullMarkdown.endsWith("\n")) {
            sb.append('\n');
        }
        sb.append(CONTENT_FENCE).append('\n');
        return sb.toString();
    }

    private static String resolveSkillId(AgentSkill skill) {
        String skillId = skill.getSkillId();
        if (skillId == null || skillId.isBlank()) {
            return skill.getName();
        }
        return skillId;
    }

    private AgentSkill findSkill(String skillName) {
        String catalogTenant = agentProperties.getDefaultTenantId();
        OverlaySkillCatalog.SkillView view = skillCatalog.getEffective(skillName, catalogTenant);
        if (view == null || !view.enabled()) {
            return null;
        }
        AgentSkill fromBundled = match(skillCatalog.bundled(), skillName);
        if (fromBundled != null) {
            return fromBundled;
        }
        return match(skillCatalog.runtime(), skillName);
    }

    private static AgentSkill match(AgentSkillRepository repository, String skillName) {
        if (repository == null) {
            return null;
        }
        List<AgentSkill> skills = repository.getAllSkills();
        if (skills == null) {
            return null;
        }
        for (AgentSkill skill : skills) {
            if (skill != null && skillName.equals(skill.getName())) {
                return skill;
            }
        }
        return null;
    }

    private static List<String> boundGroups(Toolkit toolkit, String skillName) {
        if (toolkit == null || skillName == null || skillName.isBlank()) {
            return List.of();
        }
        List<String> groups = toolkit.findSkillToolGroupsByActivateOnSkill(skillName.trim());
        if (groups == null || groups.isEmpty()) {
            return List.of();
        }
        return List.copyOf(groups);
    }

    private static boolean containsAllGroups(AgentState state, List<String> boundGroups) {
        if (boundGroups == null || boundGroups.isEmpty()) {
            return true;
        }
        if (state == null || state.getToolContext() == null) {
            return false;
        }
        List<String> activated = state.getToolContext().getActivatedGroups();
        if (activated == null || activated.isEmpty()) {
            return false;
        }
        for (String group : boundGroups) {
            if (!activated.contains(group)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllowed(RuntimeContext ctx, String skillName) {
        if (ctx == null) {
            return true;
        }
        SkillFilter filter = ctx.get(SkillFilter.class);
        if (filter == null) {
            return true;
        }
        return filter.isAllowed(skillName);
    }

    private static RuntimeContext ctxOrEmpty(RuntimeContext ctx) {
        return ctx == null ? RuntimeContext.builder().build() : ctx;
    }

    private static String truncate(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars);
    }
}
