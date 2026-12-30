package cn.com.vastbase.vastcortex.platform.usage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 用量审计站点配置。{@code retention-days <= 0} 关闭自动清理。
 */
@Component
@ConfigurationProperties(prefix = "vast-cortex.usage")
public class UsageProperties {

    /** 默认保留 90 天。 */
    public static final int DEFAULT_RETENTION_DAYS = 90;

    private int retentionDays = DEFAULT_RETENTION_DAYS;

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }
}
