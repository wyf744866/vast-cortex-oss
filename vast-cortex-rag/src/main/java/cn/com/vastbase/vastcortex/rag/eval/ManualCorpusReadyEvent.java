package cn.com.vastbase.vastcortex.rag.eval;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

/**
 * 手册语料向量索引进入 {@code READY} 时发布（启动 meta 复用或 rebuild 成功）。
 */
public record ManualCorpusReadyEvent(
        CorpusKey corpusKey,
        String trigger
) {
    public static final String TRIGGER_STARTUP_REUSE = "startup-reuse";
    public static final String TRIGGER_REBUILD = "rebuild";

    public ManualCorpusReadyEvent {
        if (corpusKey == null) {
            throw new IllegalArgumentException("corpusKey is required");
        }
        if (trigger == null || trigger.isBlank()) {
            throw new IllegalArgumentException("trigger is required");
        }
    }
}
