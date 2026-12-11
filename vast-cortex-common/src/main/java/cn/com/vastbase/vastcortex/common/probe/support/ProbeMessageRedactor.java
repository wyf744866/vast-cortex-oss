package cn.com.vastbase.vastcortex.common.probe.support;

import java.util.regex.Pattern;

/**
 * 探活失败原因脱敏：剥离 Bearer / Basic / 查询串凭据与常见厂商 Key 前缀。
 */
public final class ProbeMessageRedactor {

    private static final int MAX_MESSAGE_LENGTH = 480;

    /** Bearer 后 token；兼容 base64url（含 -_）。 */
    private static final Pattern BEARER_TOKEN = Pattern.compile(
            "(?i)(Bearer\\s+)([A-Za-z0-9._\\-+=/]+)");

    /** Basic 后凭证；标准 base64 与 base64url。 */
    private static final Pattern BASIC_TOKEN = Pattern.compile(
            "(?i)(Basic\\s+)([A-Za-z0-9+/=_\\-]+)");

    private static final Pattern QUERY_SECRET = Pattern.compile(
            "(?i)([?&](?:api[_-]?key|secret|token|password|access_token)=)([^&\\s]+)");

    /**
     * 厂商密钥形态：sk- / rk- / pk- / gsk- / api- / key- 等前缀 + 足够长的随机串。
     */
    private static final Pattern VENDOR_KEY = Pattern.compile(
            "(?i)\\b((?:sk|rk|pk|gsk|api|key)-[A-Za-z0-9._\\-]{8,})\\b");

    private ProbeMessageRedactor() {
    }

    public static String redact(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw;
        text = BEARER_TOKEN.matcher(text).replaceAll("$1***");
        text = BASIC_TOKEN.matcher(text).replaceAll("$1***");
        text = QUERY_SECRET.matcher(text).replaceAll("$1***");
        text = VENDOR_KEY.matcher(text).replaceAll("***");
        if (text.length() > MAX_MESSAGE_LENGTH) {
            text = text.substring(0, MAX_MESSAGE_LENGTH);
        }
        return text;
    }
}
