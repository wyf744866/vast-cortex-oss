package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.harness.agent.HarnessAgent;

import java.util.Objects;

/**
 * 编排一轮运行所需的已装配产物：壳、上下文、Skill 过滤与冻结快照。
 */
public record PreparedRun(
        HarnessAgent shell,
        RuntimeContext runtimeContext,
        SkillFilter skillFilter,
        AgentDefinitionConfig snapshot) {

    public PreparedRun {
        Objects.requireNonNull(shell, "shell");
        Objects.requireNonNull(runtimeContext, "runtimeContext");
        Objects.requireNonNull(skillFilter, "skillFilter");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
