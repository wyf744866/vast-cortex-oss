package cn.com.vastbase.vastcortex.platform.usage.support;

import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditRetentionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 每日低峰清理过期用量行。失败只记日志，不影响在线请求。
 */
@Component
public class UsageAuditRetentionScheduler {

    private static final Logger logger = LoggerFactory.getLogger(UsageAuditRetentionScheduler.class);

    private final UsageAuditRetentionService retentionService;

    public UsageAuditRetentionScheduler(UsageAuditRetentionService retentionService) {
        this.retentionService = retentionService;
    }

    @Scheduled(cron = "0 20 3 * * *")
    public void cleanupDaily() {
        try {
            retentionService.cleanupExpired();
        } catch (RuntimeException e) {
            logger.error("scheduled usage retention cleanup failed", e);
        }
    }
}
