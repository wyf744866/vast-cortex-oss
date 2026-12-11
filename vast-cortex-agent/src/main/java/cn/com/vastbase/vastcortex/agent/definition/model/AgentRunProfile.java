package cn.com.vastbase.vastcortex.agent.definition.model;

/**
 * 放入 {@link io.agentscope.core.agent.RuntimeContext} 的本轮编排配置。
 */
public final class AgentRunProfile {

    private final AgentDefinitionConfig snapshot;

    public AgentRunProfile(AgentDefinitionConfig snapshot) {
        this.snapshot = snapshot;
    }

    public AgentDefinitionConfig snapshot() {
        return snapshot;
    }

    public String systemPrompt() {
        return snapshot.systemPrompt();
    }
}
