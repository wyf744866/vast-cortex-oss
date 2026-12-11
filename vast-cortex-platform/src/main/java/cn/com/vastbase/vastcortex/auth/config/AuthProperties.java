package cn.com.vastbase.vastcortex.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 控制台鉴权配置。
 * <p>
 * {@code jwt-secret} 可选：非空则优先使用；为空时由 {@link cn.com.vastbase.vastcortex.auth.support.VcAuthSecretResolver}
 * 从库加载或首启自动生成并落库。启动期必须得到可用密钥，否则 fail-fast。
 */
@Component
@ConfigurationProperties(prefix = "vast-cortex.auth")
public class AuthProperties {

    /** JWT HMAC 密钥（可选）。为空则使用库内 / 首启生成的密钥。 */
    private String jwtSecret = "";

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }
}
