package cn.com.vastbase.vastcortex.agent.session.history.model;

/**
 * 工具步骤快照，JSON 形状对齐前端 {@code AgentToolStep}。
 */
public record AgentToolStepSnapshot(String name, String detail, boolean completed) {
}
