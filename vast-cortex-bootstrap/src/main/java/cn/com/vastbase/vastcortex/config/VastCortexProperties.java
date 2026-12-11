package cn.com.vastbase.vastcortex.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 主项目配置入口（前缀 {@code vast-cortex}）。
 * <p>
 * 各领域模块（rag/llm/auth 等）的配置由各自模块的 Properties 承载；
 * 本类只收 bootstrap 自身的配置段，按嵌套类分节，yml 层级与前缀一一对应。
 */
@Component
@ConfigurationProperties(prefix = "vast-cortex")
public class VastCortexProperties {

    private final AccessLog accessLog = new AccessLog();

    /** 访问日志（/api/** 与 /v1/**）配置。采样只作用于成功请求（{@code status < 400}）；异常调用始终 100% 打印。 */
    public AccessLog getAccessLog() {
        return accessLog;
    }

    public static class AccessLog {

        /** 成功请求（status &lt; 400）的访问日志采样率，取值 [0,1]。0 表示成功请求全部不打。 */
        private double sampleRate = 0.1;

        public double getSampleRate() {
            return sampleRate;
        }

        public void setSampleRate(double sampleRate) {
            this.sampleRate = Math.max(0.0, Math.min(1.0, sampleRate));
        }
    }
}
