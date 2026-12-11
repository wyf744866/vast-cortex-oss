package cn.com.vastbase.vastcortex.agent.session.scenario;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import io.agentscope.core.skill.SkillFilter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioSkillResolverTest {

    private final ScenarioSkillResolver resolver = new ScenarioSkillResolver();

    @Test
    void knowledgeQaScenarioLimitsSkill() {
        SkillFilter filter = resolver.resolve(ScenarioSkillResolver.SCENARIO_KNOWLEDGE_QA);
        assertTrue(filter.isAllowed(ScenarioSkillResolver.SKILL_KNOWLEDGE_QA));
    }

    @Test
    void migrateConvertIsUnknownNotClosed() {
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> resolver.resolve("migrate_convert"));
        assertTrue(ex.getMessage().contains("unknown scenarioId"));
        assertTrue(!ex.getMessage().contains("scenario not open"));
    }

    @Test
    void omittedScenarioAllowsAll() {
        assertDoesNotThrow(() -> resolver.resolve(null));
        assertDoesNotThrow(() -> resolver.resolve("  "));
    }

    @Test
    void closedScenarioIs400() {
        VastCortexBadRequestException rewrite = assertThrows(
                VastCortexBadRequestException.class, () -> resolver.resolve("smart_rewrite"));
        assertTrue(rewrite.getMessage().contains("scenario not open"));
        VastCortexBadRequestException slow = assertThrows(
                VastCortexBadRequestException.class, () -> resolver.resolve("slow_sql"));
        assertTrue(slow.getMessage().contains("scenario not open"));
    }

    @Test
    void unknownScenarioIs400() {
        assertThrows(VastCortexBadRequestException.class, () -> resolver.resolve("not_a_real_scenario"));
    }
}