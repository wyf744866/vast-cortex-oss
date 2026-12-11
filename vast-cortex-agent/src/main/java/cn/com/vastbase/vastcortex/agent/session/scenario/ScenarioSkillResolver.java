package cn.com.vastbase.vastcortex.agent.session.scenario;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.skill.SkillFilter;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * 将 HTTP {@code scenarioId} 映射为 {@link SkillFilter}。
 */
@Component
public class ScenarioSkillResolver {

    public static final String SCENARIO_KNOWLEDGE_QA = "knowledge_qa";
    public static final String SKILL_KNOWLEDGE_QA = "knowledge-qa";

    private static final Set<String> CLOSED_SCENARIOS = Set.of(
            "smart_rewrite",
            "slow_sql");

    private static final Map<String, SkillFilter> OPEN_SCENARIOS = Map.of(
            SCENARIO_KNOWLEDGE_QA, SkillFilter.only(SKILL_KNOWLEDGE_QA));

    public SkillFilter resolve(String scenarioId) {
        if (scenarioId == null || scenarioId.isBlank()) {
            return SkillFilter.all();
        }
        String trimmed = scenarioId.trim();
        SkillFilter open = OPEN_SCENARIOS.get(trimmed);
        if (open != null) {
            return open;
        }
        if (CLOSED_SCENARIOS.contains(trimmed)) {
            throw new VastCortexBadRequestException("scenario not open: " + trimmed);
        }
        throw new VastCortexBadRequestException("unknown scenarioId: " + trimmed);
    }
}