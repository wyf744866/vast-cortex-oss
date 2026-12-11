package cn.com.vastbase.vastcortex.auth;

/**
 * 解析并落库 {@code vc_auth_secret} 中的密钥：配置优先 → 库内已有 → 首启随机生成。
 * 实现在 platform；llm 等模块只依赖本接口，避免 llm→platform 成环。
 */
public interface AuthSecretResolver {

    /**
     * @param rowId            表内固定 id
     * @param configured       配置项值；非空则优先
     * @param randomBytes      首启生成的随机字节数
     * @param configLabel      日志用配置名
     * @param envOverrideHint  日志用环境变量提示
     */
    String resolve(
            String rowId,
            String configured,
            int randomBytes,
            String configLabel,
            String envOverrideHint);
}
