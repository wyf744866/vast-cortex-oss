package cn.com.vastbase.vastcortex.rag.corpus.ingest.policy;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParser;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.parser.DocumentParserRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code GENERIC_TOKEN}：按扩展名解析 + 全局 Token 切块（MANAGED 默认）。
 */
@Component
public class GenericTokenChunkPolicy {

    private static final Logger log = LoggerFactory.getLogger(GenericTokenChunkPolicy.class);

    private static final int MIN_CHUNK_LENGTH = 5;
    private static final int MAX_CHUNK_LENGTH = 10000;

    private final CorpusFileStore fileStore;
    private final DocumentParserRegistry parserRegistry;
    private final TokenTextSplitter splitter;

    public GenericTokenChunkPolicy(
            CorpusFileStore fileStore,
            DocumentParserRegistry parserRegistry,
            RagProperties properties) {
        this.fileStore = fileStore;
        this.parserRegistry = parserRegistry;
        RagProperties.Ingest.Rule rule = properties.getIngest().getRule();
        this.splitter = new TokenTextSplitter(
                rule.getChunkTokenSize(),
                rule.getMinChunkSizeChars(),
                MIN_CHUNK_LENGTH,
                MAX_CHUNK_LENGTH,
                true);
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
        if (sourceDocs.isEmpty()) {
            return List.of();
        }
        return splitter.apply(sourceDocs);
    }
}
