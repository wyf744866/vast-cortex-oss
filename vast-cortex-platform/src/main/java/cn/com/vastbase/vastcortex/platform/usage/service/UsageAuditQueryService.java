package cn.com.vastbase.vastcortex.platform.usage.service;

import cn.com.vastbase.vastcortex.platform.usage.dto.UsageQuery;

import java.util.Map;

/**
 * 用量汇总与明细分页查询。USER 视图由 {@link UsageQuery#getScopedUserId()} 强制收窄。
 */
public interface UsageAuditQueryService {

    Map<String, Object> summary(UsageQuery query);

    Map<String, Object> listGatewayLogs(UsageQuery query);

    Map<String, Object> listAgentRuns(UsageQuery query);
}
