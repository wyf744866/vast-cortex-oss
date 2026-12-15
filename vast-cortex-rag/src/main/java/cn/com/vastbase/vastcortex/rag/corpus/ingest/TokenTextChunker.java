package cn.com.vastbase.vastcortex.rag.corpus.ingest;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * GENERIC_TOKEN 切块：对已解析的源文档做 Token 切分。
 * MANAGED 按文件入库与（若仍保留）整库 GENERIC_TOKEN ingest 共用。
 */
@Component
public class TokenTextChunker {

    private static final int MIN_CHUNK_LENGTH = 5;
    private static final int MAX_CHUNK_LENGTH = 10000;

    private final TokenTextSplitter splitter;

    public TokenTextChunker(RagProperties properties) {
        RagProperties.Ingest.Rule rule = properties.getIngest().getRule();
        this.splitter = new TokenTextSplitter(
                rule.getChunkTokenSize(),
                rule.getMinChunkSizeChars(),
                MIN_CHUNK_LENGTH,
                MAX_CHUNK_LENGTH,
                true);
    }

    public List<Document> chunk(List<Document> sourceDocs) {
        if (sourceDocs == null || sourceDocs.isEmpty()) {
            return List.of();
        }
        return splitter.apply(sourceDocs);
    }
}
