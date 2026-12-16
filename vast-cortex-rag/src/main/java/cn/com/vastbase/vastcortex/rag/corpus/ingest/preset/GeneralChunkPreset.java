package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import cn.com.vastbase.vastcortex.rag.corpus.ingest.TokenTextChunker;
import org.springframework.ai.document.Document;

import java.util.List;
import java.util.Objects;

/**
 * general：复用现网 {@link TokenTextChunker}。
 */
public final class GeneralChunkPreset {

    private final TokenTextChunker chunker;

    public GeneralChunkPreset(TokenTextChunker chunker) {
        this.chunker = Objects.requireNonNull(chunker, "chunker");
    }

    public List<Document> chunk(List<Document> sourceDocs) {
        return chunker.chunk(sourceDocs);
    }
}
