package cn.com.vastbase.vastcortex.agent.skill.load;

import cn.com.vastbase.vastcortex.agent.context.SessionAgentStateSlots;
import cn.com.vastbase.vastcortex.agent.session.scenario.ScenarioSkillResolver;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.Toolkit;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 平台代为 load Skill 的触发层：场景 / 意图 / 续轮只决定「load 谁」，
 * 激活与正文注入一律交给 {@link SkillLoadPipeline}。
 */
@Component
public class SkillAutoLoader {

    /**
     * 编排意图可自动 load 的平台 Skill（仅这些参与意图/单 Skill 兜底）。
     */
    private static final List<String> PLATFORM_AUTOLOAD_SKILLS = List.of(
            ScenarioSkillResolver.SKILL_KNOWLEDGE_QA);

    private static final Map<String, String> SCENARIO_TO_SKILL = Map.of(
            ScenarioSkillResolver.SCENARIO_KNOWLEDGE_QA, ScenarioSkillResolver.SKILL_KNOWLEDGE_QA);

    private final SkillLoadPipeline skillLoadPipeline;

    public SkillAutoLoader(SkillLoadPipeline skillLoadPipeline) {
        this.skillLoadPipeline = Objects.requireNonNull(skillLoadPipeline, "skillLoadPipeline");
    }

    /**
     * 测一测：按场景映射 Skill，经统一管线写入会话 {@code activatedGroups}。
     */
    public RuntimeContext ensureForScenario(
            Agent agent, Toolkit toolkit, RuntimeContext ctx, String scenarioId) {
        String skillName = skillNameForScenario(scenarioId);
        if (skillName == null) {
            return ctxOrEmpty(ctx);
        }
        return skillLoadPipeline.loadSkills(agent, toolkit, ctx, List.of(skillName));
    }

    /**
     * 编排开流：按用户文本意图自动 load；无新意图时续激活本会话已 load 且仍允许的 Skill。
     * Filter 仅允许一个平台 Skill 时，无意图也可兜底 load 该 Skill。
     */
    public RuntimeContext ensureForIntent(
            Agent agent, Toolkit toolkit, RuntimeContext ctx, String userText) {
        List<String> targets = new ArrayList<>();
        String primary = resolvePrimaryAutoloadSkill(ctx, userText);
        if (primary != null) {
            targets.add(primary);
        }
        for (String previous : sessionLoadedSkills(agent, toolkit, ctx)) {
            if (!isAllowed(ctx, previous) || targets.contains(previous)) {
                continue;
            }
            targets.add(previous);
        }
        if (targets.isEmpty()) {
            return ctxOrEmpty(ctx);
        }
        return skillLoadPipeline.loadSkills(agent, toolkit, ctx, targets);
    }

    /**
     * 本轮回合主 Skill：命中意图且 filter 放行；否则在 filter 仅放行一个平台 Skill 时兜底。
     */
    private static String resolvePrimaryAutoloadSkill(RuntimeContext ctx, String userText) {
        String intentSkill = resolveIntentSkill(userText);
        if (intentSkill != null && isAllowed(ctx, intentSkill)) {
            return intentSkill;
        }
        return soleAllowedPlatformSkill(ctx);
    }

    /**
     * 从用户文本解析意图 Skill；开源版无 convert/verify 意图，无命中返回 {@code null}。
     */
    static String resolveIntentSkill(String userText) {
        return null;
    }

    static String skillNameForScenario(String scenarioId) {
        if (scenarioId == null || scenarioId.isBlank()) {
            return null;
        }
        return SCENARIO_TO_SKILL.get(scenarioId.trim());
    }

    private List<String> sessionLoadedSkills(Agent agent, Toolkit toolkit, RuntimeContext ctx) {
        try {
            AgentState state = SessionAgentStateSlots.bind(agent, ctx).getAgentState();
            return skillLoadPipeline.loadedSkillNames(toolkit, state);
        } catch (IllegalStateException ex) {
            return List.of();
        }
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

    /**
     * Filter 恰好只放行一个平台可自动 load Skill 时返回该名，否则 {@code null}。
     * {@link SkillFilter#all()} 会放行全部，不兜底，避免工具爆炸。
     */
    private static String soleAllowedPlatformSkill(RuntimeContext ctx) {
        if (ctx == null) {
            return null;
        }
        SkillFilter filter = ctx.get(SkillFilter.class);
        if (filter == null) {
            return null;
        }
        String found = null;
        int count = 0;
        for (String name : PLATFORM_AUTOLOAD_SKILLS) {
            if (!filter.isAllowed(name)) {
                continue;
            }
            count++;
            found = name;
            if (count > 1) {
                return null;
            }
        }
        return count == 1 ? found : null;
    }

    private static RuntimeContext ctxOrEmpty(RuntimeContext ctx) {
        return ctx == null ? RuntimeContext.builder().build() : ctx;
    }
}