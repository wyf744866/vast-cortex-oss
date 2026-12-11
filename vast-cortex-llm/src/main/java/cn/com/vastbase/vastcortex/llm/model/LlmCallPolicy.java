package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import io.agentscope.core.model.GenerateOptions;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.Map;

/**
 * LLM 调用策略（不可变，整体替换）：输出预算与思考参数族的运行期载体。
 * 调用方可将快照序列化持久化或跨阶段透传（字段名即序列化契约，不可改名）。
 */
public record LlmCallPolicy(int maxTokens, boolean thinkingSupported,
                            String reasoningEffort, String simpleReasoningEffort) {

    /** extraBody 顶层思考参数键（智谱系思考型模型）。 */
    private static final String EXTRA_BODY_THINKING_KEY = "thinking";

    /** {@code thinking} 参数内部键 / 值：{@code thinking: {type: enabled}}。 */
    private static final String THINKING_TYPE_KEY = "type";

    /** 有些模型不支持 disabled（请求直接失败），降档只能 enabled + reasoning_effort。 */
    private static final String THINKING_TYPE_ENABLED = "enabled";

    public String toJson() {
        return JsonUtils.toJson(this);
    }

    /** 反序列化失败（脏数据）返回 null，调用方回落当前策略。 */
    public static LlmCallPolicy fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return JsonUtils.fromJson(json, LlmCallPolicy.class);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 按本策略组装 AgentScope {@link GenerateOptions}：{@code maxTokens}（{@code >0} 才设）+ 思考参数族
     * （开关开启且档位非空时，{@code reasoningEffort} 与 {@code additionalBodyParams.thinking} 成对注入）。
     * 无任何实质字段时返回 null（等价于不传 options）。
     */
    public GenerateOptions buildGenerateOptions(String reasoningEffort) {
        boolean hasBudget = maxTokens > 0;
        boolean thinkingFamily = thinkingSupported
                && reasoningEffort != null && !reasoningEffort.isBlank();
        if (!hasBudget && !thinkingFamily) {
            return null;
        }
        GenerateOptions.Builder builder = GenerateOptions.builder();
        if (hasBudget) {
            builder.maxTokens(maxTokens);
        }
        if (thinkingFamily) {
            builder.reasoningEffort(reasoningEffort);
            builder.additionalBodyParams(Map.of(EXTRA_BODY_THINKING_KEY,
                    Map.of(THINKING_TYPE_KEY, THINKING_TYPE_ENABLED)));
        }
        return builder.build();
    }

    /**
     * Spring AI options（HTTP 网关等仍走 Spring AI 的路径）。
     * convert 路径请用 {@link #buildGenerateOptions(String)}。
     */
    public OpenAiChatOptions buildOptions(String reasoningEffort) {
        Integer maxTokensValue = maxTokens > 0 ? maxTokens : null;
        boolean thinkingFamily = thinkingSupported
                && reasoningEffort != null && !reasoningEffort.isBlank();
        if (maxTokensValue == null && !thinkingFamily) {
            return null;
        }
        OpenAiChatOptions.Builder builder = OpenAiChatOptions.builder();
        if (maxTokensValue != null) {
            builder.maxTokens(maxTokensValue);
        }
        if (thinkingFamily) {
            builder.reasoningEffort(reasoningEffort);
            builder.extraBody(Map.of(EXTRA_BODY_THINKING_KEY,
                    Map.of(THINKING_TYPE_KEY, THINKING_TYPE_ENABLED)));
        }
        return builder.build();
    }
}
