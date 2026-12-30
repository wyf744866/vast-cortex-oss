package cn.com.vastbase.vastcortex.platform.usage.service.impl;

import cn.com.vastbase.vastcortex.platform.usage.config.UsageProperties;
import cn.com.vastbase.vastcortex.platform.usage.mapper.AgentRunAuditMapper;
import cn.com.vastbase.vastcortex.platform.usage.mapper.GatewayUsageLogMapper;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditRetentionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 按天清理过期用量行。用量日志是追加型审计，到期物理删除是本能力的产品要求。
 */
@Service
public class UsageAuditRetentionServiceImpl implements UsageAuditRetentionService {

    private static final Logger logger = LoggerFactory.getLogger(UsageAuditRetentionServiceImpl.class);

    private final UsageProperties properties;
    private final GatewayUsageLogMapper gatewayUsageLogMapper;
    private final AgentRunAuditMapper agentRunAuditMapper;

    public UsageAuditRetentionServiceImpl(
            UsageProperties properties,
            GatewayUsageLogMapper gatewayUsageLogMapper,
            AgentRunAuditMapper agentRunAuditMapper) {
        this.properties = properties;
        this.gatewayUsageLogMapper = gatewayUsageLogMapper;
        this.agentRunAuditMapper = agentRunAuditMapper;
    }

    @Override
    public void cleanupExpired() {
        int days = properties.getRetentionDays();
        if (days <= 0) {
            return;
        }
        Instant cutoff = Instant.now().minus(days, ChronoUnit.DAYS);
        try {
            int gatewayDeleted = deleteGateway(cutoff);
            int agentDeleted = deleteAgent(cutoff);
            logger.info(
                    "usage retention cleanup done, days={}, gatewayDeleted={}, agentDeleted={}",
                    days,
                    gatewayDeleted,
                    agentDeleted);
        } catch (RuntimeException e) {
            logger.error("usage retention cleanup failed, days={}", days, e);
        }
    }

    private int deleteGateway(Instant cutoff) {
        int total = 0;
        int batch;
        do {
            batch = gatewayUsageLogMapper.deleteExpired(cutoff, UsageAuditConstants.RETENTION_DELETE_BATCH);
            total += batch;
        } while (batch >= UsageAuditConstants.RETENTION_DELETE_BATCH);
        return total;
    }

    private int deleteAgent(Instant cutoff) {
        int total = 0;
        int batch;
        do {
            batch = agentRunAuditMapper.deleteExpired(cutoff, UsageAuditConstants.RETENTION_DELETE_BATCH);
            total += batch;
        } while (batch >= UsageAuditConstants.RETENTION_DELETE_BATCH);
        return total;
    }
}
