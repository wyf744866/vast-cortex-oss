package cn.com.vastbase.vastcortex.auth;

/**
 * 鉴权相关可调常量（便于后续转配置）。
 */
public final class AuthConstants {

    /** JWT 有效期（小时）。 */
    public static final int JWT_TTL_HOURS = 8;

    public static final String BEARER_PREFIX = "Bearer ";

    /** 业务 API Key 明文前缀。 */
    public static final String API_KEY_PLAIN_PREFIX = "vc_";

    /** 随机部分字节数（编码为 hex 后追加在前缀后）。 */
    public static final int API_KEY_RANDOM_BYTES = 24;

    /** 列表展示用 prefix 长度（含 {@link #API_KEY_PLAIN_PREFIX}）。 */
    public static final int API_KEY_PREFIX_DISPLAY_CHARS = 11;

    /** {@code vc_auth_secret} 表中 JWT 密钥行的固定 id。 */
    public static final String JWT_SECRET_ROW_ID = "jwt";

    /** {@code vc_auth_secret} 表中 LLM API Key 加密主密钥行的固定 id。 */
    public static final String LLM_CRYPTO_SECRET_ROW_ID = "llm-crypto";

    /** 首启自动生成 JWT 密钥的随机字节数（Base64 后远超 HS256 下限）。 */
    public static final int JWT_SECRET_RANDOM_BYTES = 48;

    /** 首启自动生成 LLM AES-256 密钥的随机字节数（须恰好 32，再 Base64）。 */
    public static final int LLM_CRYPTO_SECRET_RANDOM_BYTES = 32;

    /** HS256 密钥材料最短字节数。 */
    public static final int JWT_SECRET_MIN_BYTES = 32;

    /** API Key 名称最大长度（与 {@code vc_api_key.name} VARCHAR 对齐）。 */
    public static final int API_KEY_NAME_MAX_LENGTH = 128;

    /** 登录同一客户端键在窗口内允许的最大尝试次数。 */
    public static final int LOGIN_MAX_ATTEMPTS_PER_WINDOW = 10;

    /** 登录限流窗口（毫秒）。 */
    public static final long LOGIN_RATE_WINDOW_MS = 60_000L;

    /**
     * 种子管理员默认明文；仅用于「建议改密」探测，不参与登录成功判定。
     * 与 V1 Flyway 种子账号 admin / admin123 对齐。
     */
    public static final String SEEDED_DEFAULT_ADMIN_PASSWORD = "admin123";

    /** 与 V1 Flyway 种子行 {@code password_hash} 一致（admin / admin123，BCrypt cost 10）。 */
    public static final String SEEDED_DEFAULT_ADMIN_PASSWORD_HASH =
            "$2a$10$GIJIUnb7dsuDEX9zd95.7.pTQW..oLjChFCxr49TcqyQ8AlY7xkqq";

    /** 新密码最短 UTF-8 字节数。 */
    public static final int ADMIN_PASSWORD_MIN_LENGTH = 6;

    /**
     * 新密码最长 UTF-8 字节数。BCrypt 只使用前 72 字节，超长会静默截断，
     * 必须按字节校验，不能用 Java {@code String.length()}（UTF-16 代码单元）。
     */
    public static final int ADMIN_PASSWORD_MAX_LENGTH = 72;

    /**
     * JWT 密码版本缓存 TTL（毫秒）。命中则跳过 SELECT；改密成功后显式覆盖缓存。
     */
    public static final long PASSWORD_VERSION_CACHE_TTL_MS = 45_000L;

    /** JWT 中密码版本声明，改密后旧 token 校验失败。 */
    public static final String JWT_CLAIM_PASSWORD_VERSION = "pwdv";

    /** 写入 JWT 的密码版本十六进制长度。 */
    public static final int PASSWORD_VERSION_HEX_CHARS = 16;

    private AuthConstants() {
    }
}

