package cn.com.vastbase.vastcortex.api.dto;

/**
 * 资源摘要是否可用。与 {@link cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus} 解耦，
 * 避免「连通但摘要接口缺失」被画成红灯。
 */
public enum SummaryStatus {

    /** 尚无摘要 */
    NONE,
    /** 摘要可用 */
    AVAILABLE,
    /** 连通通过但摘要不可用 */
    UNAVAILABLE;

    public static SummaryStatus fromString(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        try {
            return SummaryStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }
}
