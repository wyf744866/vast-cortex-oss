package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.auth.AuthConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 登录进程内限流（按客户端键滑动固定窗口），抑制默认弱口令下的在线爆破。
 * 多实例各自计数，不做分布式聚合。
 */
@Component
public class LoginAttemptGuard {

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    /**
     * 记录一次尝试；超过窗口上限则抛 429。
     *
     * @param clientKey 通常为远端 IP；空则归入 {@code "unknown"}
     */
    public void consumeOrThrow(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "unknown" : clientKey.trim();
        long now = System.currentTimeMillis();
        Window window = windows.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs >= AuthConstants.LOGIN_RATE_WINDOW_MS) {
                return new Window(now, new AtomicInteger(1));
            }
            existing.count.incrementAndGet();
            return existing;
        });
        if (window.count.get() > AuthConstants.LOGIN_MAX_ATTEMPTS_PER_WINDOW) {
            throw new VastCortexException(VastCortexErrorCode.TOO_MANY_REQUESTS);
        }
    }

    private static final class Window {
        private final long windowStartMs;
        private final AtomicInteger count;

        private Window(long windowStartMs, AtomicInteger count) {
            this.windowStartMs = windowStartMs;
            this.count = count;
        }
    }
}
