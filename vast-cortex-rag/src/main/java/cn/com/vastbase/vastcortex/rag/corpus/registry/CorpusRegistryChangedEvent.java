package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;

import java.util.Objects;

/**
 * {@link CorpusRegistry} 工具面成员变更时发布（新建 enabled 库、enabled 切换、删除）。
 */
public record CorpusRegistryChangedEvent(CorpusKey corpusKey, CorpusRegistryChangeType changeType) {

    public CorpusRegistryChangedEvent {
        Objects.requireNonNull(corpusKey, "corpusKey is required");
        Objects.requireNonNull(changeType, "changeType is required");
    }
}
