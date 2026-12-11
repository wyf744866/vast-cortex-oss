package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeCasRow;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import org.slf4j.Logger;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Function;

/**
 * 探活写库 CAS 编排：配置变更放弃、去抖动决策、冲突重试、可用性翻转回调。
 */
public final class ProbeCasSupport {

    private ProbeCasSupport() {
    }

    @FunctionalInterface
    public interface Writer {
        boolean updateCas(String id,
                          int expectedFailures,
                          Instant configUpdatedAt,
                          ProbeWriteDecision decision);
    }

    /**
     * @param resourceLabel 日志用短名，如 knowledge / evaluation / mcp
     * @param onAvailabilityFlipped 可用性翻转时回调；可为 {@code null}
     */
    public static void writeWithCas(String id,
                                    ProbeCasRow seed,
                                    Instant configUpdatedAt,
                                    ProbeAttempt attempt,
                                    boolean gateRuntime,
                                    Function<String, Optional<? extends ProbeCasRow>> reload,
                                    Writer writer,
                                    Runnable onAvailabilityFlipped,
                                    Logger log,
                                    String resourceLabel) {
        ProbeCasRow row = seed;
        int maxAttempts = ProbeWriteSupport.PROBE_WRITE_CAS_MAX_RETRIES + 1;
        for (int i = 0; i < maxAttempts; i++) {
            if (i > 0) {
                Optional<? extends ProbeCasRow> found = reload.apply(id);
                if (found.isEmpty()) {
                    return;
                }
                row = found.get();
            }
            if (configUpdatedAt != null
                    && row.getUpdatedAt() != null
                    && !configUpdatedAt.equals(row.getUpdatedAt())) {
                log.warn("abandon stale {} probe after config change: id={}", resourceLabel, id);
                return;
            }
            ConnectionProbeFields probe = row.getProbe();
            ProbeWriteDecision decision = ProbeWriteSupport.decide(probe, attempt, gateRuntime);
            boolean written = writer.updateCas(
                    id, probe.getProbeFailures(), configUpdatedAt, decision);
            if (!written) {
                continue;
            }
            if (decision.isAvailabilityFlipped() && onAvailabilityFlipped != null) {
                onAvailabilityFlipped.run();
            }
            log.info("{} probe done: id={}, status={}, flipped={}",
                    resourceLabel, id, decision.getStatus(), decision.isAvailabilityFlipped());
            return;
        }
        log.warn("{} probe write CAS exhausted for id={}", resourceLabel, id);
    }
}
