package cn.com.vastbase.vastcortex.agent.usage;

/**
 * Agent Run 审计 SPI。实现放在 bootstrap，agent 模块不依赖 platform。
 * 无实现时调用方视为 no-op。
 */
public interface AgentRunAuditSink {

    /**
     * 提交一条已剥离正文的 Run 终态。实现须异步且不得向调用方抛出。
     */
    void record(AgentRunAuditRecord record);
}
