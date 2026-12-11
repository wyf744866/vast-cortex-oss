package cn.com.vastbase.vastcortex.auth.support;

import cn.com.vastbase.vastcortex.auth.AuthConstants;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 用户名 → 密码版本的短 TTL 缓存，避免每次 JWT 校验都 SELECT 管理员行。
 * 改密成功后应 {@link #put} 新版本（同时覆盖旧值）。
 */
public final class PasswordVersionCache {

    private final ConcurrentHashMap<String, CachedVersion> versions = new ConcurrentHashMap<>();
    private final long ttlMs;
    private final LongSupplier clock;

    public PasswordVersionCache() {
        this(AuthConstants.PASSWORD_VERSION_CACHE_TTL_MS, System::currentTimeMillis);
    }

    PasswordVersionCache(long ttlMs, LongSupplier clock) {
        this.ttlMs = ttlMs;
        this.clock = clock;
    }

    /**
     * 未命中或已过期返回 {@code null}。
     */
    public String get(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        CachedVersion cached = versions.get(username);
        if (cached == null) {
            return null;
        }
        if (cached.expiresAtMillis <= clock.getAsLong()) {
            versions.remove(username, cached);
            return null;
        }
        return cached.version;
    }

    public void put(String username, String version) {
        if (username == null || username.isBlank() || version == null) {
            return;
        }
        long expiresAt = clock.getAsLong() + ttlMs;
        versions.put(username, new CachedVersion(version, expiresAt));
    }

    public void invalidate(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        versions.remove(username);
    }

    private static final class CachedVersion {
        private final String version;
        private final long expiresAtMillis;

        private CachedVersion(String version, long expiresAtMillis) {
            this.version = version;
            this.expiresAtMillis = expiresAtMillis;
        }
    }
}
