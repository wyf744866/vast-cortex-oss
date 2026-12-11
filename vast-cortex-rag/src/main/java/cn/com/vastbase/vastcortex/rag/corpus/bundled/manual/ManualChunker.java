package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.CorpusChunker;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 手册语料切块：对 {@link ManualPdfLoader} 产出的章节 / 整本源文档做段内 {@link TokenTextSplitter}，
 * 参数取自 {@link RagProperties.Ingest.Manual}（独立于规则侧）。第二参为 {@code minChunkSizeChars}
 * （标点截断前最小字符数），非 overlap。不读 PDF、不做清洗——清洗在 Loader 侧完成。
 */
@Component
public class ManualChunker implements CorpusChunker {

    private static final int MIN_CHUNK_LENGTH = 5;
    private static final int MAX_CHUNK_LENGTH = 10000;

    private final TokenTextSplitter splitter;

    public ManualChunker(RagProperties properties) {
        RagProperties.Ingest.Manual manual = properties.getIngest().getManual();
        // 第二参是 TokenTextSplitter 的 minChunkSizeChars（标点截断前最小字符数），非 overlap。
        this.splitter = new TokenTextSplitter(
                manual.getChunkTokenSize(),
                manual.getMinChunkSizeChars(),
                MIN_CHUNK_LENGTH,
                MAX_CHUNK_LENGTH,
                true);
    }

    @Override
    public CorpusKey corpusKey() {
        return BundledCorpusKeys.MANUAL;
    }

    @Override
    public List<Document> chunk(List<Document> docs) {
        if (docs == null || docs.isEmpty()) {
            return List.of();
        }
        return splitter.apply(docs);
    }
}
