package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.config.AgentToolkitSyncAsyncConfig;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistryChangeType;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistryChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 语料库变更只负责把事件交给 {@link AgentToolkitSurface}。
 */
@Component
public class CorpusToolkitSyncListener {

    private static final Logger log = LoggerFactory.getLogger(CorpusToolkitSyncListener.class);

    private final AgentToolkitSurface toolkitSurface;

    public CorpusToolkitSyncListener(AgentToolkitSurface toolkitSurface) {
        this.toolkitSurface = toolkitSurface;
    }

    @Async(AgentToolkitSyncAsyncConfig.CORPUS_TOOLKIT_SYNC_EXECUTOR)
    @EventListener
    public void onCorpusRegistryChanged(CorpusRegistryChangedEvent event) {
        CorpusKey key = event.corpusKey();
        CorpusRegistryChangeType type = event.changeType();
        log.info("Corpus registry changed: key={}, type={}", key, type);
        toolkitSurface.refreshAfterCorpusChange(key, type);
    }
}
