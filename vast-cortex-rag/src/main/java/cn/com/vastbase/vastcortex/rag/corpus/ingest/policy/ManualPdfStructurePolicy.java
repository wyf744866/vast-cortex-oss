package cn.com.vastbase.vastcortex.rag.corpus.ingest.policy;

import cn.com.vastbase.vastcortex.rag.corpus.bundled.manual.ManualChunker;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.manual.ManualPdfLoader;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code MANUAL_PDF_STRUCTURE}：书签章切 + 段内 Token 切块。
 */
@Component
public class ManualPdfStructurePolicy {

    private final ManualPdfLoader loader;
    private final ManualChunker chunker;

    public ManualPdfStructurePolicy(ManualPdfLoader loader, ManualChunker chunker) {
        this.loader = loader;
        this.chunker = chunker;
    }

    public List<Document> ingest(Path knowledgeRoot, CorpusDefinition definition) throws IOException {
        List<Document> sourceDocs = loader.loadDirectory(knowledgeRoot, definition.directoryName());
        return chunker.chunk(sourceDocs);
    }
}
