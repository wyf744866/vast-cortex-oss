package cn.com.vastbase.vastcortex.rag.corpus.ingest.policy;

import cn.com.vastbase.vastcortex.rag.corpus.ingest.TokenTextChunker;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code GENERIC_TOKEN}：按扩展名解析 + Token 切块。
 * MANAGED 按文件流水线后，整库 ingest 仅保留给仍走 {@link cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusIngestPipeline}
 * 的路径；新入库走 {@link TokenTextChunker}。
 */
@Component
public class GenericTokenChunkPolicy {

    private static final Logger log = LoggerFactory.getLogger(GenericTokenChunkPolicy.class);

    private final CorpusFileStore fileStore;
    private final DocumentParserRegistry parserRegistry;
    private final TokenTextChunker chunker;

    public GenericTokenChunkPolicy(
            CorpusFileStore fileStore,
            DocumentParserRegistry parserRegistry,
            TokenTextChunker chunker) {
        this.fileStore = fileStore;
        this.parserRegistry = parserRegistry;
        this.chunker = chunker;
    }

    public List<Document> ingest(Path knowledgeRoot, CorpusDefinition definition) throws IOException {
        Path corpusDir = knowledgeRoot.resolve(definition.directoryName());
        List<CorpusFileRef> refs = fileStore.scan(corpusDir, ChunkPolicyType.GENERIC_TOKEN);
        List<Document> sourceDocs = new ArrayList<>();
        for (CorpusFileRef ref : refs) {
            String ext = ref.extension();
            Optional<DocumentParser> parser = parserRegistry.find(ext);
            if (parser.isEmpty()) {
                log.debug("No parser for extension .{}: {}", ext, ref.relativePath());
                continue;
            }
            sourceDocs.addAll(parser.get().parse(ref));
        }
        return chunker.chunk(sourceDocs);
    }
}
