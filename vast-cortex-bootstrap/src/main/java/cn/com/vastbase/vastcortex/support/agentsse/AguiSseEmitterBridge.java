package cn.com.vastbase.vastcortex.support.agentsse;

import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiEventAccumulator;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import io.agentscope.core.agui.encoder.AguiEventEncoder;
import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * 将 AG-UI 事件流桥接到 MVC {@link SseEmitter}：编码、keepalive、空闲续期、断线 interrupt。
 * 控制台与对外共用；threadId 出站改写由调用方决定（控制台恒等，对外做 Key 映射还原）。
 */
@Component
public class AguiSseEmitterBridge {

    private static final Logger log = LoggerFactory.getLogger(AguiSseEmitterBridge.class);
    private static final String KEEPALIVE_COMMENT = "keepalive";
    private static final int KEEPALIVE_SCHEDULER_POOL_SIZE = 1;

    private final AguiEventEncoder encoder = new AguiEventEncoder();
    private final ScheduledExecutorService keepaliveScheduler = Executors.newScheduledThreadPool(
            KEEPALIVE_SCHEDULER_POOL_SIZE, daemonFactory("agui-sse-keepalive-sched-"));
    private final ExecutorService keepaliveWriters = Executors.newFixedThreadPool(
            AgentSessionConstants.SSE_KEEPALIVE_WRITE_POOL_SIZE,
            daemonFactory("agui-sse-keepalive-write-"));

    public SseEmitter bridge(AguiSseBridgeRequest request) {
        Objects.requireNonNull(request, "request");
        long idleWindowMs = AgentSessionConstants.SSE_EMITTER_TIMEOUT_MS;
        long turnBudgetMs = AgentSessionConstants.SSE_TURN_TIMEOUT_MS;
        SseEmitter emitter = new SseEmitter(idleWindowMs);
        AtomicBoolean finished = new AtomicBoolean(false);
        PublicAguiEventAccumulator accumulator = request.accumulator();
        final Disposable[] subscription = new Disposable[1];
        final ScheduledFuture<?>[] keepalive = new ScheduledFuture[1];
        final ScheduledFuture<?>[] turnDeadline = new ScheduledFuture[1];
        SseIdleTimeoutExtender idleExtender = new SseIdleTimeoutExtender(
                currentHttpRequest(),
                System.currentTimeMillis(),
                idleWindowMs,
                turnBudgetMs,
                finished);

        Runnable cleanup = () -> {
            if (keepalive[0] != null) {
                keepalive[0].cancel(false);
                keepalive[0] = null;
            }
            if (turnDeadline[0] != null) {
                turnDeadline[0].cancel(false);
                turnDeadline[0] = null;
            }
            if (subscription[0] != null && !subscription[0].isDisposed()) {
                subscription[0].dispose();
            }
            closeQuietly(request.turnLock());
        };

        emitter.onCompletion(() -> finish(request, accumulator, finished, false, cleanup));
        emitter.onTimeout(() -> {
            accumulator.markAborted();
            interruptQuietly(request);
            finish(request, accumulator, finished, true, cleanup);
            emitter.complete();
        });
        emitter.onError(error -> {
            accumulator.markAborted();
            interruptQuietly(request);
            finish(request, accumulator, finished, true, cleanup);
        });

        keepalive[0] = keepaliveScheduler.scheduleAtFixedRate(
                () -> sendKeepalive(emitter, idleExtender, finished, request, accumulator, cleanup),
                AgentSessionConstants.SSE_KEEPALIVE_INTERVAL_MS,
                AgentSessionConstants.SSE_KEEPALIVE_INTERVAL_MS,
                TimeUnit.MILLISECONDS);

        turnDeadline[0] = keepaliveScheduler.schedule(
                () -> {
                    if (finished.get()) {
                        return;
                    }
                    log.info("AG-UI turn timeout threadId={}", request.clientThreadId());
                    accumulator.markAborted();
                    interruptQuietly(request);
                    finish(request, accumulator, finished, true, cleanup);
                    emitter.complete();
                },
                turnBudgetMs,
                TimeUnit.MILLISECONDS);

        Flux<AguiEvent> events = request.events();
        subscription[0] = events.subscribe(
                event -> {
                    try {
                        String payload = encodeWithClientThreadId(
                                event, request.storeThreadId(), request.clientThreadId());
                        emitter.send(SseEmitter.event()
                                .data(payload, MediaType.TEXT_EVENT_STREAM));
                        idleExtender.extend();
                    } catch (IOException ex) {
                        log.info("AG-UI client disconnected threadId={}", request.clientThreadId());
                        accumulator.markAborted();
                        interruptQuietly(request);
                        finish(request, accumulator, finished, true, cleanup);
                        emitter.completeWithError(ex);
                    }
                },
                error -> {
                    log.warn("AG-UI stream error threadId={}: {}",
                            request.clientThreadId(), error.toString());
                    accumulator.markAborted();
                    interruptQuietly(request);
                    finish(request, accumulator, finished, true, cleanup);
                    emitter.completeWithError(error);
                },
                () -> {
                    finish(request, accumulator, finished, false, cleanup);
                    emitter.complete();
                });
        return emitter;
    }

    private void sendKeepalive(
            SseEmitter emitter,
            SseIdleTimeoutExtender idleExtender,
            AtomicBoolean finished,
            AguiSseBridgeRequest request,
            PublicAguiEventAccumulator accumulator,
            Runnable cleanup) {
        if (finished.get()) {
            return;
        }
        AtomicBoolean settled = new AtomicBoolean(false);
        Future<?> write = keepaliveWriters.submit(() -> {
            try {
                emitter.send(SseEmitter.event().comment(KEEPALIVE_COMMENT));
                if (!settled.compareAndSet(false, true)) {
                    return;
                }
                idleExtender.extend();
            } catch (IOException e) {
                if (!settled.compareAndSet(false, true)) {
                    return;
                }
                log.info("AG-UI client disconnected during keepalive threadId={}",
                        request.clientThreadId());
                accumulator.markAborted();
                interruptQuietly(request);
                finish(request, accumulator, finished, true, cleanup);
                emitter.complete();
            } catch (Exception e) {
                settled.compareAndSet(false, true);
                log.debug("AG-UI keepalive skipped: {}", e.toString());
            }
        });
        keepaliveScheduler.schedule(() -> {
            if (!settled.compareAndSet(false, true)) {
                return;
            }
            write.cancel(true);
            log.info("AG-UI keepalive send timed out threadId={}", request.clientThreadId());
            accumulator.markAborted();
            interruptQuietly(request);
            finish(request, accumulator, finished, true, cleanup);
            emitter.complete();
        }, AgentSessionConstants.SSE_KEEPALIVE_SEND_TIMEOUT_MS, TimeUnit.MILLISECONDS);
    }

    private void finish(
            AguiSseBridgeRequest request,
            PublicAguiEventAccumulator accumulator,
            AtomicBoolean finished,
            boolean aborted,
            Runnable cleanup) {
        if (!finished.compareAndSet(false, true)) {
            cleanup.run();
            return;
        }
        if (aborted) {
            accumulator.markAborted();
        }
        PublicAguiEventAccumulator.Snapshot snap = accumulator.seal();
        if (snap != null && request.onComplete() != null) {
            request.onComplete().accept(snap);
        }
        cleanup.run();
    }

    private String encodeWithClientThreadId(AguiEvent event, String storeThreadId, String clientThreadId) {
        String encoded = encoder.encode(event);
        if (storeThreadId.equals(clientThreadId)) {
            return stripSseDataPrefix(encoded);
        }
        String rewritten = encoded.replace(
                "\"threadId\":\"" + storeThreadId + "\"",
                "\"threadId\":\"" + clientThreadId + "\"");
        return stripSseDataPrefix(rewritten);
    }

    /**
     * {@link AguiEventEncoder#encode} 已带 {@code data: ...\n\n}；
     * Spring {@link SseEmitter} 会再包一层，这里只保留 JSON 正文。
     */
    static String stripSseDataPrefix(String encoded) {
        String text = encoded;
        if (text.startsWith("data:")) {
            text = text.substring("data:".length());
        }
        if (text.startsWith(" ")) {
            text = text.substring(1);
        }
        if (text.endsWith("\n\n")) {
            text = text.substring(0, text.length() - 2);
        } else if (text.endsWith("\n")) {
            text = text.substring(0, text.length() - 1);
        }
        return text;
    }

    private static void interruptQuietly(AguiSseBridgeRequest request) {
        try {
            request.processResult().interrupt(request.storeThreadId());
        } catch (Exception e) {
            log.debug("AG-UI interrupt ignored: {}", e.toString());
        }
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // ignore
        }
    }

    private static HttpServletRequest currentHttpRequest() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs)) {
            return null;
        }
        return attrs.getRequest();
    }

    private static ThreadFactory daemonFactory(String namePrefix) {
        return new ThreadFactory() {
            private final AtomicInteger seq = new AtomicInteger();

            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, namePrefix + seq.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        };
    }

    /**
     * AG-UI SSE 桥接入参。
     */
    public record AguiSseBridgeRequest(
            Flux<AguiEvent> events,
            String clientThreadId,
            String storeThreadId,
            PublicAguiEventAccumulator accumulator,
            AutoCloseable turnLock,
            AguiRequestProcessor.ProcessResult processResult,
            Consumer<PublicAguiEventAccumulator.Snapshot> onComplete) {

        public AguiSseBridgeRequest {
            Objects.requireNonNull(events, "events");
            Objects.requireNonNull(clientThreadId, "clientThreadId");
            Objects.requireNonNull(storeThreadId, "storeThreadId");
            Objects.requireNonNull(accumulator, "accumulator");
            Objects.requireNonNull(turnLock, "turnLock");
            Objects.requireNonNull(processResult, "processResult");
        }
    }
}
