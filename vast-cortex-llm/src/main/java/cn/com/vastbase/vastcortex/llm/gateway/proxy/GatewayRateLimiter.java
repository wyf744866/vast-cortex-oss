package cn.com.vastbase.vastcortex.llm.gateway.proxy;

import cn.com.vastbase.vastcortex.common.exception.VastCortexTooManyRequestsException;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 按项目（API Key 名）的固定一分钟窗口限流。limit &lt;= 0 表示关闭。
 */
@Component
public class GatewayRateLimiter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final String ANONYMOUS_PROJECT = "_anonymous";

    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public void check(String project, int limitPerMinute) {
        if (limitPerMinute <= 0) {
            return;
        }
        String key = (project == null || project.isBlank()) ? ANONYMOUS_PROJECT : project;
        long now = System.currentTimeMillis();
        Window window = windows.compute(key, (k, existing) -> {
            if (existing == null || now - existing.startMillis >= WINDOW_MILLIS) {
                return new Window(now);
            }
            return existing;
        });
        int count = window.counter.incrementAndGet();
        if (count > limitPerMinute) {
            throw new VastCortexTooManyRequestsException(
                    "gateway rate limit exceeded for project: " + key);
        }
    }

    private static final class Window {
        private final long startMillis;
        private final AtomicInteger counter = new AtomicInteger(0);

        private Window(long startMillis) {
            this.startMillis = startMillis;
        }
    }
}
