package cn.com.vastbase.vastcortex.rag.eval;

import cn.com.vastbase.vastcortex.rag.config.ManualEvalAsyncConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MANUAL 向量 READY 后异步跑全量金标；仅 {@code vast-cortex.rag.eval.enabled=true} 时装配。
 * 未通过或异常只打日志，不阻断进程。正在跑时再收到 READY 则跳过（防重入）。
 */
@Component
@ConditionalOnProperty(name = "vast-cortex.rag.eval.enabled", havingValue = "true")
public class ManualEvalOnReadyListener {

    private static final Logger log = LoggerFactory.getLogger(ManualEvalOnReadyListener.class);

    private final ManualRetrieveEvalService manualRetrieveEvalService;
    private final AtomicBoolean running = new AtomicBoolean(false);

    public ManualEvalOnReadyListener(ManualRetrieveEvalService manualRetrieveEvalService) {
        this.manualRetrieveEvalService = manualRetrieveEvalService;
    }

    @Async(ManualEvalAsyncConfig.MANUAL_EVAL_EXECUTOR)
    @EventListener
    public void onManualCorpusReady(ManualCorpusReadyEvent event) {
        if (!running.compareAndSet(false, true)) {
            log.info("manual eval on READY skipped (already running), trigger={}", event.trigger());
            return;
        }
        try {
            runEval(event);
        } finally {
            running.set(false);
        }
    }

    private void runEval(ManualCorpusReadyEvent event) {
        log.info("manual eval on READY: trigger={}, starting full gold set", event.trigger());
        try {
            ManualEvalReport report = manualRetrieveEvalService.evaluateDefaultGold();
            if (report.passed()) {
                log.info("manual eval on READY: passed=true hit_rate={} noise_rate={} total={} note={}",
                        report.hitRate(), report.noiseRate(), report.total(), report.passNote());
            } else {
                log.warn("manual eval on READY: passed=false hit_rate={} noise_rate={} total={} note={}",
                        report.hitRate(), report.noiseRate(), report.total(), report.passNote());
            }
        } catch (Exception e) {
            log.error("manual eval on READY failed (trigger={}): {}", event.trigger(), e.getMessage(), e);
        }
    }
}
