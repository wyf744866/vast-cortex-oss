package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;

import java.time.Instant;

/**
 * 探活结果去抖动与落库决策。连续失败未达阈值时不改可用性状态；成功立即清零。
 */
public final class ProbeWriteSupport {

    /** 连续失败达到该次数才落不可用态；后续可转 {@code @Value}。 */
    public static final int PROBE_FAILURE_THRESHOLD = 3;

    /** 探活写库 CAS 冲突时的最大重试次数（不含首次）。 */
    public static final int PROBE_WRITE_CAS_MAX_RETRIES = 2;

    private ProbeWriteSupport() {
    }

    /**
     * 按当前库内状态与本次探针结论，计算应写入的探活列。
     * 失败时保留上次成功摘要；{@code lastOkAt} 仅在成功时更新。
     * {@code UNPROBED} 首次失败立即落失败态（落实 D8「探不通暂不下发」），
     * 已处于可下发态时仍按阈值去抖动。
     */
    public static ProbeWriteDecision decide(ConnectionProbeFields probe,
                                            ProbeAttempt attempt,
                                            boolean gateRuntime) {
        if (probe == null) {
            return decide(ProbeStatus.UNPROBED, 0, null, null, attempt, gateRuntime);
        }
        return decide(
                probe.getProbeStatus(),
                probe.getProbeFailures(),
                probe.getProbeSummary(),
                probe.getLastOkAt(),
                attempt,
                gateRuntime);
    }

    /**
     * 按当前库内状态与本次探针结论，计算应写入的探活列。
     * 失败时保留上次成功摘要；{@code lastOkAt} 仅在成功时更新。
     * {@code UNPROBED} 首次失败立即落失败态（落实 D8「探不通暂不下发」），
     * 已处于可下发态时仍按阈值去抖动。
     */
    public static ProbeWriteDecision decide(ProbeStatus previousStatus,
                                            int previousFailures,
                                            String previousSummary,
                                            Instant previousLastOkAt,
                                            ProbeAttempt attempt,
                                            boolean gateRuntime) {
        Instant now = Instant.now();
        ProbeStatus prev = previousStatus == null ? ProbeStatus.UNPROBED : previousStatus;
        int failures = Math.max(0, previousFailures);

        if (attempt.isSuccess()) {
            String summary = attempt.getSummaryJson() != null
                    ? attempt.getSummaryJson()
                    : previousSummary;
            boolean flipped = gateRuntime && !ProbeStatus.isDeliverable(prev);
            return new ProbeWriteDecision(
                    ProbeStatus.OK,
                    0,
                    null,
                    summary,
                    now,
                    now,
                    flipped);
        }

        int nextFailures = failures + 1;
        ProbeStatus nextStatus = prev;
        if (prev == ProbeStatus.UNPROBED || nextFailures >= PROBE_FAILURE_THRESHOLD) {
            nextStatus = attempt.getStatus();
        }
        boolean flipped = gateRuntime
                && ProbeStatus.isDeliverable(prev)
                && !ProbeStatus.isDeliverable(nextStatus);
        return new ProbeWriteDecision(
                nextStatus,
                nextFailures,
                attempt.getMessage(),
                previousSummary,
                now,
                previousLastOkAt,
                flipped);
    }

    /**
     * 模型点测：不做去抖动，立即落成成功或失败态；不参与 runtime gate。
     */
    public static ProbeWriteDecision decideImmediate(ProbeAttempt attempt) {
        return decideImmediate(null, null, attempt);
    }

    /**
     * 模型点测写库决策；失败时保留上次成功摘要与 {@code lastOkAt}。
     */
    public static ProbeWriteDecision decideImmediate(String previousSummary,
                                                     Instant previousLastOkAt,
                                                     ProbeAttempt attempt) {
        Instant now = Instant.now();
        if (attempt.isSuccess()) {
            String summary = attempt.getSummaryJson() != null
                    ? attempt.getSummaryJson()
                    : previousSummary;
            return new ProbeWriteDecision(
                    ProbeStatus.OK,
                    0,
                    null,
                    summary,
                    now,
                    now,
                    false);
        }
        return new ProbeWriteDecision(
                attempt.getStatus(),
                1,
                attempt.getMessage(),
                previousSummary,
                now,
                previousLastOkAt,
                false);
    }
}
