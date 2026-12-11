package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.common.probe.model.ConnectionProbeFields;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * 探活展示视图：管理面响应共用的六个探活字段。
 *
 * <p>宿主 DTO 以 {@code @JsonUnwrapped} 持有本类，字段平铺为顶层 JSON 键（probeStatus 等），
 * 契约与字段平铺时代码完全一致。{@link #of(ConnectionProbeFields)} 是
 * 「探活字段 → 响应字段」映射的唯一出处。
 */
@Schema(description = "探活结果")
public class ProbeView {

    @Schema(description = "探活连通状态：UNPROBED / OK / AUTH_FAILED / UNREACHABLE / BAD_RESPONSE 等")
    private String probeStatus;

    @Schema(description = "最近一次探活失败原因（成功时为 null；已脱敏）")
    private String probeMessage;

    @Schema(description = "探活摘要 JSON；内容随资源类型不同，失败时可能保留上次成功摘要")
    private String probeSummary;

    @Schema(description = "摘要可用性：NONE / AVAILABLE / UNAVAILABLE（响应侧推导，不落库）")
    private String summaryStatus;

    @Schema(description = "最近一次探活时间（成功或失败均更新）")
    private Instant lastProbeAt;

    @Schema(description = "最近一次探活成功时间")
    private Instant lastOkAt;

    public static ProbeView of(ConnectionProbeFields probe) {
        ProbeView view = new ProbeView();
        ProbeStatus status = probe.getProbeStatus();
        view.probeStatus = ProbeResponseSupport.statusName(status);
        view.probeMessage = probe.getProbeMessage();
        view.probeSummary = probe.getProbeSummary();
        view.summaryStatus = ProbeResponseSupport.deriveSummaryStatus(status, probe.getProbeSummary());
        view.lastProbeAt = probe.getLastProbeAt();
        view.lastOkAt = probe.getLastOkAt();
        return view;
    }

    public String getProbeStatus() {
        return probeStatus;
    }

    public String getProbeMessage() {
        return probeMessage;
    }

    public String getProbeSummary() {
        return probeSummary;
    }

    public String getSummaryStatus() {
        return summaryStatus;
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }
}
