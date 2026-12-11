package cn.com.vastbase.vastcortex.common.probe.model;

import java.time.Instant;

/**
 * 探活写库决策：只更新探活列，是否翻转可用性由 {@link #isAvailabilityFlipped()} 表达。
 * 摘要可用性不落库，由管理面响应侧推导。
 */
public final class ProbeWriteDecision {

    private final ProbeStatus status;
    private final int failures;
    private final String message;
    private final String summaryJson;
    private final Instant lastProbeAt;
    private final Instant lastOkAt;
    private final boolean availabilityFlipped;

    public ProbeWriteDecision(ProbeStatus status,
                              int failures,
                              String message,
                              String summaryJson,
                              Instant lastProbeAt,
                              Instant lastOkAt,
                              boolean availabilityFlipped) {
        this.status = status;
        this.failures = failures;
        this.message = message;
        this.summaryJson = summaryJson;
        this.lastProbeAt = lastProbeAt;
        this.lastOkAt = lastOkAt;
        this.availabilityFlipped = availabilityFlipped;
    }

    public ProbeStatus getStatus() {
        return status;
    }

    public int getFailures() {
        return failures;
    }

    public String getMessage() {
        return message;
    }

    public String getSummaryJson() {
        return summaryJson;
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }

    public boolean isAvailabilityFlipped() {
        return availabilityFlipped;
    }
}
