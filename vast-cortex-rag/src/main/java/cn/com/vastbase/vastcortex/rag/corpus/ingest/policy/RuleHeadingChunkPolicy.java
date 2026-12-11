package cn.com.vastbase.vastcortex.rag.corpus.ingest.policy;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleChunkLoader;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.rule.RuleChunker;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code RULE_HEADING}：按 {@code ###} 预切 + Token 切块。
 */
@Component
public class RuleHeadingChunkPolicy {

    private final RuleChunkLoader loader;
    private final RuleChunker chunker;

    public RuleHeadingChunkPolicy(RuleChunkLoader loader, RuleChunker chunker) {
        this.loader = loader;
        this.chunker = chunker;
    }

    public List<Document> ingest(Path knowledgeRoot, CorpusDefinition definition) throws IOException {
        List<Document> sourceDocs = loader.loadDirectory(knowledgeRoot, definition.directoryName());
        return chunker.chunk(sourceDocs);
    }
}
