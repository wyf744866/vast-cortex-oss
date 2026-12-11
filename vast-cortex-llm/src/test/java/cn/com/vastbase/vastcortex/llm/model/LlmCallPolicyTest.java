package cn.com.vastbase.vastcortex.llm.model;

import io.agentscope.core.model.GenerateOptions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LlmCallPolicyTest {

    /** 开关开启 + 档位非空：max_tokens 与思考参数族成对携带。 */
    @Test
    void buildOptionsPairsBudgetWithThinkingWhenSupported() {
        LlmCallPolicy policy = new LlmCallPolicy(16384, true, "high", "low");

        OpenAiChatOptions options = policy.buildOptions(policy.simpleReasoningEffort());

        assertEquals(16384, options.getMaxTokens());
        assertEquals("low", options.getReasoningEffort());
        assertEquals(Map.of("type", "enabled"), options.getExtraBody().get("thinking"));
    }

    /** 开关关闭：仅携带 max_tokens，思考参数族不注入。 */
    @Test
    void buildOptionsDegradesToBudgetOnlyWhenSwitchOff() {
        LlmCallPolicy policy = new LlmCallPolicy(16384, false, "high", "low");

        OpenAiChatOptions options = policy.buildOptions(policy.reasoningEffort());

        assertEquals(16384, options.getMaxTokens());
        assertNull(options.getReasoningEffort());
        assertNull(options.getExtraBody());
    }

    /** max-tokens=0 且档位为空：options 整体为 null。 */
    @Test
    void buildOptionsReturnsNullWhenFullyDegraded() {
        LlmCallPolicy policy = new LlmCallPolicy(0, true, "high", "");

        assertNull(policy.buildOptions(policy.simpleReasoningEffort()));
    }

    @Test
    void buildGenerateOptionsPairsBudgetWithThinkingWhenSupported() {
        LlmCallPolicy policy = new LlmCallPolicy(16384, true, "high", "low");

        GenerateOptions options = policy.buildGenerateOptions(policy.simpleReasoningEffort());

        assertEquals(16384, options.getMaxTokens());
        assertEquals("low", options.getReasoningEffort());
        assertEquals(Map.of("type", "enabled"), options.getAdditionalBodyParams().get("thinking"));
    }

    @Test
    void buildGenerateOptionsReturnsNullWhenFullyDegraded() {
        LlmCallPolicy policy = new LlmCallPolicy(0, true, "high", "");

        assertNull(policy.buildGenerateOptions(policy.simpleReasoningEffort()));
    }

    /** JSON 快照往返与脏数据回落（字段名即序列化契约）。 */
    @Test
    void jsonRoundTripAndDirtyFallback() {
        LlmCallPolicy policy = new LlmCallPolicy(8192, true, "high", "low");

        assertEquals(policy, LlmCallPolicy.fromJson(policy.toJson()));
        assertNull(LlmCallPolicy.fromJson(null));
        assertNull(LlmCallPolicy.fromJson("  "));
        assertNull(LlmCallPolicy.fromJson("{not-json"));
    }
}
