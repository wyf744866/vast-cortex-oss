package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusChunker;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 规则语料切块：对 {@link RuleChunkLoader} 已按 {@code ###} 预切的块再跑 {@link TokenTextSplitter}，
 * 参数取自 {@link RagProperties.Ingest.Rule}。第二参为 {@code minChunkSizeChars}（标点截断前最小字符数），非 overlap。
 */
@Component
public class RuleChunker implements CorpusChunker {

    private static final int MIN_CHUNK_LENGTH = 5;
    private static final int MAX_CHUNK_LENGTH = 10000;

    private final TokenTextSplitter splitter;

    public RuleChunker(RagProperties properties) {
        RagProperties.Ingest.Rule rule = properties.getIngest().getRule();
        // 第二参是 TokenTextSplitter 的 minChunkSizeChars（标点截断前最小字符数），非 overlap。
        this.splitter = new TokenTextSplitter(
                rule.getChunkTokenSize(),
                rule.getMinChunkSizeChars(),
                MIN_CHUNK_LENGTH,
                MAX_CHUNK_LENGTH,
                true);
    }

    @Override
    public CorpusKey corpusKey() {
        return BundledCorpusKeys.RULE;
    }

    @Override
    public List<Document> chunk(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        return splitter.apply(docs);
    }
}
