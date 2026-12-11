package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 系统 Embedding 换绑后，内置语料索引与新模型不再匹配，统一标待重建。
 */
@Component
public class SystemEmbeddingChangeMarksCorpusStaleListener {

    private static final Logger log =
            LoggerFactory.getLogger(SystemEmbeddingChangeMarksCorpusStaleListener.class);

    private final CorpusRegistry corpusRegistry;

    public SystemEmbeddingChangeMarksCorpusStaleListener(CorpusRegistry corpusRegistry) {
        this.corpusRegistry = corpusRegistry;
    }

    @EventListener
    public void onSystemEmbeddingChanged(SystemEmbeddingAssignmentChangedEvent event) {
        int marked = corpusRegistry.markAllIndexStale();
        log.info(
                "system embedding changed ({} -> {}); marked {} corpora indexStale",
                event.getPreviousModelId(),
                event.getCurrentModelId(),
                marked);
    }
}
