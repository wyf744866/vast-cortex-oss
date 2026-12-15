package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import cn.com.vastbase.vastcortex.rag.vector.ingest.ManagedCorpusIndexer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 系统 Embedding 换绑后，内置语料标待重建；已打开的自建库重新判定兼容性并卸检索槽。
 */
@Component
public class SystemEmbeddingChangeMarksCorpusStaleListener {

    private static final Logger log =
            LoggerFactory.getLogger(SystemEmbeddingChangeMarksCorpusStaleListener.class);

    private final CorpusRegistry corpusRegistry;
    private final ManagedCorpusIndexer managedCorpusIndexer;

    public SystemEmbeddingChangeMarksCorpusStaleListener(
            CorpusRegistry corpusRegistry,
            ManagedCorpusIndexer managedCorpusIndexer) {
        this.corpusRegistry = corpusRegistry;
        this.managedCorpusIndexer = managedCorpusIndexer;
    }

    @EventListener
    public void onSystemEmbeddingChanged(SystemEmbeddingAssignmentChangedEvent event) {
        int marked = corpusRegistry.markAllIndexStale();
        managedCorpusIndexer.onSystemEmbeddingChanged();
        log.info(
                "system embedding changed ({} -> {}); marked {} corpora indexStale; refreshed managed attach",
                event.getPreviousModelId(),
                event.getCurrentModelId(),
                marked);
    }
}
