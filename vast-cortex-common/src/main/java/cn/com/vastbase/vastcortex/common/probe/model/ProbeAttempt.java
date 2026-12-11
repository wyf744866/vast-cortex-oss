package cn.com.vastbase.vastcortex.common.probe.model;

import cn.com.vastbase.vastcortex.common.probe.support.ProbeMessageRedactor;

/**
 * 单次探针原始结论（尚未应用去抖动）。
 * 摘要可用性由管理面响应侧 {@code ProbeResponseSupport.deriveSummaryStatus} 推导，此处不携带。
 */
public final class ProbeAttempt {

    private final ProbeStatus status;
    private final String message;
    private final String summaryJson;

    private ProbeAttempt(ProbeStatus status, String message, String summaryJson) {
        this.status = status;
        this.message = ProbeMessageRedactor.redact(message);
        this.summaryJson = summaryJson;
    }

    public static ProbeAttempt ok(String summaryJson) {
        return new ProbeAttempt(ProbeStatus.OK, null, summaryJson);
    }

    public static ProbeAttempt okWithoutSummary(String message) {
        return new ProbeAttempt(ProbeStatus.OK, message, null);
    }

    public static ProbeAttempt failure(ProbeStatus status, String message) {
        if (status == null || status == ProbeStatus.OK || status == ProbeStatus.UNPROBED) {
            throw new IllegalArgumentException("failure status required");
        }
        return new ProbeAttempt(status, message, null);
    }

    public ProbeStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    public String getSummaryJson() {
        return summaryJson;
    }

    public boolean isSuccess() {
        return status == ProbeStatus.OK;
    }
}
