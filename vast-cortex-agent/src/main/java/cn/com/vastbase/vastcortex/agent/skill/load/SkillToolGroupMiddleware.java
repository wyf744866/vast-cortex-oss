package cn.com.vastbase.vastcortex.agent.skill.load;

import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.harness.agent.skill.runtime.SkillLoadTool;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Harness {@link SkillLoadTool} 加载成功后激活 {@link io.agentscope.core.tool.SkillToolGroup}，
 * 对齐 AgentScope {@code SkillBox} 在 skill load 后启用绑定工具组的行为。
 */
@Component
public class SkillToolGroupMiddleware implements MiddlewareBase {

    private final SkillToolGroupActivation skillToolGroupActivation;

    public SkillToolGroupMiddleware(SkillToolGroupActivation skillToolGroupActivation) {
        this.skillToolGroupActivation = skillToolGroupActivation;
    }

    @Override
    public int order() {
        return 0;
    }

    @Override
    public Flux<AgentEvent> onActing(
            Agent agent,
            RuntimeContext ctx,
            ActingInput input,
            Function<ActingInput, Flux<AgentEvent>> next) {
        Map<String, String> skillIdByCallId = indexLoadSkillCalls(input);
        if (skillIdByCallId.isEmpty()) {
            return next.apply(input);
        }
        return next.apply(input)
                .concatMap(
                        event -> {
                            if (event instanceof ToolResultEndEvent end) {
                                tryActivateAfterLoad(agent, ctx, skillIdByCallId, end);
                            }
                            return Mono.just(event);
                        });
    }

    private void tryActivateAfterLoad(
            Agent agent,
            RuntimeContext ctx,
            Map<String, String> skillIdByCallId,
            ToolResultEndEvent end) {
        if (end.getState() != ToolResultState.SUCCESS) {
            return;
        }
        if (!SkillLoadTool.TOOL_NAME.equals(end.getToolCallName())) {
            return;
        }
        String skillId = skillIdByCallId.get(end.getToolCallId());
        if (skillId == null || skillId.isBlank()) {
            return;
        }
        if (agent == null || agent.getToolkit() == null) {
            return;
        }
        skillToolGroupActivation.activateAfterSkillLoad(agent.getToolkit(), ctx, agent, skillId);
    }

    private static Map<String, String> indexLoadSkillCalls(ActingInput input) {
        Map<String, String> out = new HashMap<>();
        if (input == null || input.toolCalls() == null) {
            return out;
        }
        List<ToolUseBlock> toolCalls = input.toolCalls();
        for (ToolUseBlock toolCall : toolCalls) {
            if (toolCall == null || !SkillLoadTool.TOOL_NAME.equals(toolCall.getName())) {
                continue;
            }
            String skillId = stringInput(toolCall, "skillId");
            if (skillId == null || skillId.isBlank()) {
                continue;
            }
            String callId = toolCall.getId();
            if (callId != null && !callId.isBlank()) {
                out.put(callId, skillId.trim());
            }
        }
        return out;
    }

    private static String stringInput(ToolUseBlock toolCall, String key) {
        Map<String, Object> input = toolCall.getInput();
        if (input == null || !input.containsKey(key)) {
            return null;
        }
        Object value = input.get(key);
        if (value == null) {
            return null;
        }
        String text = value.toString();
        if (text.isBlank()) {
            return null;
        }
        return text;
    }
}
