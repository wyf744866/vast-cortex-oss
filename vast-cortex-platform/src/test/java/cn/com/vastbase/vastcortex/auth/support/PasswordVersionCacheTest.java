package cn.com.vastbase.vastcortex.auth.support;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PasswordVersionCacheTest {

    @Test
    void putGetAndInvalidate() {
        PasswordVersionCache cache = new PasswordVersionCache(1_000L, () -> 10L);
        cache.put("admin", "v1");
        assertEquals("v1", cache.get("admin"));
        cache.invalidate("admin");
        assertNull(cache.get("admin"));
    }

    @Test
    void expiredEntryIsMiss() {
        AtomicLong now = new AtomicLong(1000L);
        PasswordVersionCache cache = new PasswordVersionCache(30L, now::get);
        cache.put("admin", "v1");
        assertEquals("v1", cache.get("admin"));
        now.set(1030L);
        assertNull(cache.get("admin"));
    }

    @Test
    void putOverwritesPreviousVersion() {
        PasswordVersionCache cache = new PasswordVersionCache(1_000L, () -> 0L);
        cache.put("admin", "v1");
        cache.put("admin", "v2");
        assertEquals("v2", cache.get("admin"));
    }
}
