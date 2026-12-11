package cn.com.vastbase.vastcortex.mcp.client.exception;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.mcp.client.McpToolCallResult;

/**
 * 官方 SDK 调用失败后的本仓收口。探活读 {@link #getProbeAttempt()}，
 * {@code tools/call} 读 {@link #getToolCallResult()}，两边来自同一次映射。
 */
public final class McpClientException extends RuntimeException {

    private final McpToolCallResult toolCallResult;
    private final ProbeAttempt probeAttempt;

    public McpClientException(McpToolCallResult toolCallResult, ProbeAttempt probeAttempt) {
        super(toolCallResult.getErrorMessage());
        this.toolCallResult = toolCallResult;
        this.probeAttempt = probeAttempt;
    }

    public McpToolCallResult getToolCallResult() {
        return toolCallResult;
    }

    public ProbeAttempt getProbeAttempt() {
        return probeAttempt;
    }
}
