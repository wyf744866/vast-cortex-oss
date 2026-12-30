package cn.com.vastbase.vastcortex.platform.usage.service;

import cn.com.vastbase.vastcortex.platform.usage.dto.AgentRunAuditWriteRequest;

/**
 * Agent Run 审计异步写入。同一 {@code runId} 回写同一行（HITL resume）。
 */
public interface AgentRunAuditService {

    /**
     * 入队写入或回写一条 Run 终态。失败不影响调用方。
     */
    void recordAsync(AgentRunAuditWriteRequest request);

    /**
     * 在当前线程同步落库。供已处于审计写入池内的调用方使用，避免二次入队。
     */
    void record(AgentRunAuditWriteRequest request);
}
