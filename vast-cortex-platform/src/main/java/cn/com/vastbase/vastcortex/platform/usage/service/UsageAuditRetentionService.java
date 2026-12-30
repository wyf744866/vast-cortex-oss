package cn.com.vastbase.vastcortex.platform.usage.service;

/**
 * 按留存天数清理过期用量行。
 */
public interface UsageAuditRetentionService {

    /**
     * 删除早于截止时间的网关与 Agent 审计行。{@code retention-days <= 0} 时跳过。
     */
    void cleanupExpired();
}
