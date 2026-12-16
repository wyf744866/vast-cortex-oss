package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.rag.corpus.ingest.TokenTextChunker;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetId;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetSupport;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 入库切块按语料当前预设分派。general 走 {@link TokenTextChunker}，不新增 {@code ChunkPolicyType}。
 */
@Component
public class ChunkPresetDispatcher {

    private final GeneralChunkPreset general;
    private final SeparatorChunkPreset separator;
    private final QaChunkPreset qa;
    private final BookChunkPreset book;
    private final LawsChunkPreset laws;
    private final SemanticChunkPreset semantic;

    public ChunkPresetDispatcher(TokenTextChunker tokenTextChunker, EmbeddingGateway embeddingGateway) {
        this.general = new GeneralChunkPreset(tokenTextChunker);
        this.separator = new SeparatorChunkPreset();
        this.qa = new QaChunkPreset();
        this.book = new BookChunkPreset();
        this.laws = new LawsChunkPreset();
        this.semantic = new SemanticChunkPreset(embeddingGateway);
    }

    public List<Document> chunk(ChunkPolicy policy, List<Document> sourceDocs) {
        String paramsJson = policy == null ? null : policy.paramsJson();
        ChunkPresetId preset = ChunkPresetSupport.resolveOrGeneral(paramsJson);
        return switch (preset) {
            case GENERAL -> general.chunk(sourceDocs);
            case SEPARATOR -> separator.chunk(sourceDocs);
            case QA -> qa.chunk(sourceDocs);
            case BOOK -> book.chunk(sourceDocs);
            case LAWS -> laws.chunk(sourceDocs);
            case SEMANTIC -> semantic.chunk(sourceDocs);
        };
    }
}
