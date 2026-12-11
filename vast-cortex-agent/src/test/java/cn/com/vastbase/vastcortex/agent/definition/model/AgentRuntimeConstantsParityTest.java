package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 锚定后端 runtime 常量数值，供与前端 {@code agentRuntimeConfig.ts} 手工对齐。
 * 前端暂无单测设施；改常量时两侧必须同步，本测试失败即提示漏改。
 */
class AgentRuntimeConstantsParityTest {

    @Test
    void runtimeBoundsMatchDocumentedFrontendMirror() {
        assertEquals(10, AgentDefinitionConstants.RUNTIME_MAX_ITERS_DEFAULT);
        assertEquals(1, AgentDefinitionConstants.RUNTIME_MAX_ITERS_MIN);
        assertEquals(500, AgentDefinitionConstants.RUNTIME_MAX_ITERS_MAX);

        assertEquals(2, AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_DEFAULT);
        assertEquals(0, AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_MIN);
        assertEquals(9, AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_MAX);

        assertTrue(AgentDefinitionConstants.RUNTIME_COMPACTION_ENABLED_DEFAULT);
        assertEquals(0, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT);
        assertEquals(0, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN);
        assertEquals(1_000, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN);
        assertEquals(2_000_000, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX);
        assertEquals(50, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT);
        assertEquals(0, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN);
        assertEquals(2_000, AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX);
        assertEquals(20, AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT);
        assertEquals(1, AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_MIN);
        assertEquals(200, AgentDefinitionConstants.RUNTIME_COMPACTION_KEEP_MESSAGES_MAX);

        assertTrue(AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_ENABLED_DEFAULT);
        assertEquals(80_000, AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT);
        assertEquals(5_000, AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN);
        assertEquals(1_000_000, AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX);

        assertEquals(4, AgentDefinitionConstants.RUNTIME_SHELLS_PER_SURFACE_MAX);
    }

    @Test
    void defaultsSingletonsAreStable() {
        assertSame(AgentRuntimeConfig.defaults(), AgentRuntimeConfig.defaults());
        assertSame(AgentCompactionConfig.defaults(), AgentCompactionConfig.defaults());
        assertSame(
                AgentToolResultEvictionConfig.defaults(),
                AgentToolResultEvictionConfig.defaults());
    }
}
