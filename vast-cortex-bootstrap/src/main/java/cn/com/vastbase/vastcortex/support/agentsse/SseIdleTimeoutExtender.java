package cn.com.vastbase.vastcortex.support.agentsse;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 将容器异步超时从「建连起算的总时长」改成空闲窗口，并受墙钟上限钳制。
 * <p>
 * Tomcat 用 {@code now - lastAsyncStart > timeout}，写出不会重置起点，
 * 因此每次成功写出把 timeout 设成「已过时间 + idleWindowMs」，且不超过 turnBudgetMs。
 * 控制台与对外 AG-UI SSE 桥共用。
 */
public final class SseIdleTimeoutExtender {

    private static final Logger log = LoggerFactory.getLogger(SseIdleTimeoutExtender.class);

    private final HttpServletRequest request;
    private final long openedAtMs;
    private final long idleWindowMs;
    private final long turnBudgetMs;
    private final AtomicBoolean terminated;

    public SseIdleTimeoutExtender(
            HttpServletRequest request,
            long openedAtMs,
            long idleWindowMs,
            long turnBudgetMs,
            AtomicBoolean terminated) {
        this.request = request;
        this.openedAtMs = openedAtMs;
        this.idleWindowMs = idleWindowMs <= 0 ? 0 : idleWindowMs;
        this.turnBudgetMs = turnBudgetMs <= 0 ? Long.MAX_VALUE : turnBudgetMs;
        this.terminated = terminated;
    }

    public long openedAtMs() {
        return openedAtMs;
    }

    public void extend() {
        if (request == null || terminated.get() || idleWindowMs <= 0) {
            return;
        }
        try {
            if (!request.isAsyncStarted()) {
                return;
            }
            long timeoutMs = nextTimeoutMs(System.currentTimeMillis());
            request.getAsyncContext().setTimeout(timeoutMs);
        } catch (RuntimeException e) {
            log.debug("sse idle timeout not extended: {}", e.getMessage());
        }
    }

    long nextTimeoutMs(long nowMs) {
        long elapsed = nowMs - openedAtMs;
        if (elapsed < 0) {
            elapsed = 0;
        }
        long idleDeadline = elapsed + idleWindowMs;
        return Math.min(idleDeadline, turnBudgetMs);
    }
}
