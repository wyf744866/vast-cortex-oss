package cn.com.vastbase.vastcortex.platform.usage.service;

import cn.com.vastbase.vastcortex.platform.usage.dto.GatewayUsageWriteRequest;

/**
 * 网关用量异步写入。落库失败只记日志，不向调用方抛出。
 */
public interface GatewayUsageLogService {

    /**
     * 入队写入一条网关用量终态。队列满或写库失败不影响调用方。
     */
    void recordAsync(GatewayUsageWriteRequest request);
}
