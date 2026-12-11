package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;

import java.time.Instant;

/**
 * 模型点测结果：供管理面展示，失败不改 enabled。
 * 成功仅表示上游可达并返回可用回复，不代表当前方言下 tool/thinking 已验证。
 */
public final class ModelProbeResult {

    private final ProbeStatus probeStatus;
    private final String message;
    private final Instant lastProbeAt;

    private ModelProbeResult(ProbeStatus probeStatus, String message, Instant lastProbeAt) {
        this.probeStatus = probeStatus;
        this.message = message;
        this.lastProbeAt = lastProbeAt;
    }

    public static ModelProbeResult success(Instant lastProbeAt) {
        return new ModelProbeResult(ProbeStatus.OK, null, lastProbeAt);
    }

    public static ModelProbeResult failure(ProbeStatus status, String message, Instant lastProbeAt) {
        ProbeStatus s = status == null ? ProbeStatus.BAD_RESPONSE : status;
        return new ModelProbeResult(s, message, lastProbeAt);
    }

    public ProbeStatus getProbeStatus() {
        return probeStatus;
    }

    public String getMessage() {
        return message;
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public boolean isSuccess() {
        return probeStatus == ProbeStatus.OK;
    }
}
