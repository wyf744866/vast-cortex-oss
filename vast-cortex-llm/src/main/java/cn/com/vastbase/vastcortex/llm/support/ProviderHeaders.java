package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 供应商静态出站 headers：校验、敏感键脱敏、掩码写回合并、出站过滤。
 * 公开方法在「无有效头」时返回空 Map，不返回 null。
 */
public final class ProviderHeaders {

    private static final Map<String, String> EMPTY = Map.of();

    /**
     * 写闸与出站共用：鉴权/传输保留头 + JDK HttpClient 受限名 + Content-Type（由栈自行设置）。
     */
    private static final Set<String> RESERVED = Set.of(
            "authorization",
            "host",
            "content-length",
            "transfer-encoding",
            "connection",
            "expect",
            "upgrade",
            "content-type");

    private static final String[] SENSITIVE_PARTS = {
            "authorization", "api_key", "apikey", "token", "secret", "password", "cookie"
    };

    private ProviderHeaders() {
    }

    /**
     * 规范化并校验；空 / null → 空 Map。保留头拒写；键大小写不敏感去重（后者拒绝）；
     * 值须为可打印 ASCII（兼容 JDK HttpClient）。
     */
    public static Map<String, String> normalizeForWrite(Map<String, String> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> out = new LinkedHashMap<>();
        Set<String> seenLower = new LinkedHashSet<>();
        for (Map.Entry<String, String> entry : incoming.entrySet()) {
            String rawKey = entry.getKey();
            if (rawKey == null || rawKey.isBlank()) {
                throw new VastCortexBadRequestException("provider headers key must be non-blank");
            }
            String key = rawKey.trim();
            if (!isValidHeaderName(key)) {
                throw new VastCortexBadRequestException("provider headers key is invalid: " + key);
            }
            if (isReserved(key)) {
                throw new VastCortexBadRequestException(
                        "provider headers must not override reserved header: " + key);
            }
            String lower = key.toLowerCase(Locale.ROOT);
            if (!seenLower.add(lower)) {
                throw new VastCortexBadRequestException(
                        "provider headers key duplicates (case-insensitive): " + key);
            }
            String value = entry.getValue();
            if (value == null) {
                throw new VastCortexBadRequestException("provider headers value must be a string: " + key);
            }
            if (!isValidHeaderValue(value)) {
                throw new VastCortexBadRequestException(
                        "provider headers value must be printable ASCII: " + key);
            }
            out.put(key, value);
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * 更新合并：新对象缺键 = 删除；敏感键值为掩码/空白 = 按大小写不敏感保留旧值；
     * 新敏感键仅给掩码 → 400。空结果 → 空 Map。
     */
    public static Map<String, String> mergeForUpdate(Map<String, String> incoming,
                                                     Map<String, String> existing) {
        if (incoming == null || incoming.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> existingByLower = indexByLowerKey(existing);
        Map<String, String> staged = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : incoming.entrySet()) {
            String rawKey = entry.getKey();
            if (rawKey == null || rawKey.isBlank()) {
                throw new VastCortexBadRequestException("provider headers key must be non-blank");
            }
            String key = rawKey.trim();
            String value = entry.getValue();
            if (value == null) {
                throw new VastCortexBadRequestException("provider headers value must be a string: " + key);
            }
            if (isSensitiveKey(key) && SecretWriteGuard.shouldKeepExisting(value)) {
                String kept = existingByLower.get(key.toLowerCase(Locale.ROOT));
                if (kept == null) {
                    throw new VastCortexBadRequestException(
                            "provider headers new sensitive key requires a real value: " + key);
                }
                staged.put(key, kept);
                continue;
            }
            staged.put(key, value);
        }
        return normalizeForWrite(staged);
    }

    /** 管理面读回：敏感键打码，其它明文。入参 null/空 → 空 Map。 */
    public static Map<String, String> redact(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String key = entry.getKey();
            if (isSensitiveKey(key)) {
                out.put(key, SecretWriteGuard.PROVIDER_MASK);
            } else {
                out.put(key, entry.getValue());
            }
        }
        return Collections.unmodifiableMap(out);
    }

    public static boolean isSensitiveKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String normalized = key.replace('-', '_').toLowerCase(Locale.ROOT);
        for (String part : SENSITIVE_PARTS) {
            if (normalized.contains(part)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isReserved(String key) {
        if (key == null) {
            return false;
        }
        return RESERVED.contains(key.trim().toLowerCase(Locale.ROOT));
    }

    /** 防御性拷贝；跳过 null 键/值；空 → 空 Map。 */
    public static Map<String, String> copyOrEmpty(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            out.put(entry.getKey(), entry.getValue());
        }
        return out.isEmpty() ? EMPTY : Collections.unmodifiableMap(out);
    }

    /**
     * 出站过滤：跳过空白键、保留头、null 值。空 → 空 Map。
     * 网关 / AgentScope / RestClient / Probe 共用，避免多份清单漂移。
     */
    public static Map<String, String> sanitizeForOutbound(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isBlank() || isReserved(key)) {
                continue;
            }
            String value = entry.getValue();
            if (value == null) {
                continue;
            }
            out.put(key, value);
        }
        return out.isEmpty() ? EMPTY : Collections.unmodifiableMap(out);
    }

    /**
     * ProbeHttp 等路径：Bearer（若有 apiKey）+ 静态头（经 {@link #sanitizeForOutbound}）。
     * 二者皆空时返回空 Map。
     */
    public static Map<String, String> mergeIntoOutbound(Map<String, String> headers, String apiKey) {
        Map<String, String> out = new LinkedHashMap<>();
        if (apiKey != null && !apiKey.isBlank()) {
            out.put("Authorization", "Bearer " + apiKey);
        }
        out.putAll(sanitizeForOutbound(headers));
        return out.isEmpty() ? EMPTY : out;
    }

    /** 缓存指纹：稳定顺序 key=value。 */
    public static String fingerprint(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        TreeMap<String, String> ordered = new TreeMap<>();
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            ordered.put(e.getKey(), e.getValue() == null ? "" : e.getValue());
        }
        for (Map.Entry<String, String> e : ordered.entrySet()) {
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }

    private static Map<String, String> indexByLowerKey(Map<String, String> existing) {
        if (existing == null || existing.isEmpty()) {
            return EMPTY;
        }
        Map<String, String> byLower = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : existing.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.isBlank() || entry.getValue() == null) {
                continue;
            }
            byLower.put(key.trim().toLowerCase(Locale.ROOT), entry.getValue());
        }
        return byLower;
    }

    private static boolean isValidHeaderName(String key) {
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c <= 0x20 || c == 0x7F || c == ':') {
                return false;
            }
        }
        return true;
    }

    /** JDK HttpClient 要求 header 值为可打印 ASCII（含空格，不含控制字符 / DEL / 非 ASCII）。 */
    private static boolean isValidHeaderValue(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }
}
