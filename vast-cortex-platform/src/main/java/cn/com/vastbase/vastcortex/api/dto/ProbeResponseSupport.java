package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;

import java.time.Instant;

/**
 * 管理面探活字段填充工具。
 */
public final class ProbeResponseSupport {

    private ProbeResponseSupport() {
    }

    /**
     * 将探活状态转为响应字符串；{@code null} 视为 {@link ProbeStatus#UNPROBED}。
     */
    public static String statusName(ProbeStatus status) {
        if (status == null) {
            return ProbeStatus.UNPROBED.name();
        }
        return status.name();
    }

    /**
     * 由探活状态与摘要 JSON 推导摘要可用性（响应侧，不落库）。
     */
    public static String deriveSummaryStatus(ProbeStatus status, String summaryJson) {
        if (summaryJson != null && !summaryJson.isBlank()) {
            return SummaryStatus.AVAILABLE.name();
        }
        if (status == ProbeStatus.OK) {
            return SummaryStatus.UNAVAILABLE.name();
        }
        return SummaryStatus.NONE.name();
    }

    /** 最近一次探活时间；无探活字段时返回 {@code null}。 */
    public static Instant lastProbeAt(ConnectionProbeFields probe) {
        if (probe == null) {
            return null;
        }
        return probe.getLastProbeAt();
    }

    /** 最近一次探活成功时间；无探活字段时返回 {@code null}。 */
    public static Instant lastOkAt(ConnectionProbeFields probe) {
        if (probe == null) {
            return null;
        }
        return probe.getLastOkAt();
    }
}
