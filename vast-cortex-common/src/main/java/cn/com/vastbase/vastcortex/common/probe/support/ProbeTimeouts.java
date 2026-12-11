package cn.com.vastbase.vastcortex.common.probe.support;

import java.time.Duration;
import java.time.Instant;

/**
 * 探活共享超时与调度间隔。领域专用常量放在各自探针模块。
 */
public final class ProbeTimeouts {

    public static final Duration PROBE_CONNECT_TIMEOUT = Duration.ofSeconds(5);
    public static final Duration PROBE_READ_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration SCHEDULED_PROBE_INTERVAL = Duration.ofMinutes(5);
    /**
     * 全量 sweep 连接级节流：距上次探活不足该间隔则跳过，避免 list 触发重复打上游。
     * 单连接手动/创建后探活不受此限制。
     */
    public static final Duration MIN_REPROBE_INTERVAL = Duration.ofMinutes(1);

    private ProbeTimeouts() {
    }

    public static boolean isWithinMinReprobeInterval(Instant lastProbeAt) {
        if (lastProbeAt == null) {
            return false;
        }
        Instant floor = Instant.now().minus(MIN_REPROBE_INTERVAL);
        return !lastProbeAt.isBefore(floor);
    }
}
