package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.embedding.EmbeddingGateway;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;

import java.util.ArrayList;
import java.util.List;

/**
 * semantic：按空行拆段，用系统 embedding 的余弦相似度合并相邻段。
 * embedding 不可用时直接失败，不回退 general。
 */
public final class SemanticChunkPreset {

    private static final String UNAVAILABLE = "系统 embedding 不可用，无法使用 semantic 分块";

    private final EmbeddingGateway embeddingGateway;

    public SemanticChunkPreset(EmbeddingGateway embeddingGateway) {
        this.embeddingGateway = embeddingGateway;
    }

    public List<Document> chunk(List<Document> sourceDocs) {
        EmbeddingModel model = requireModel();
        return ChunkPresetTexts.each(sourceDocs, text -> split(text, model));
    }

    private EmbeddingModel requireModel() {
        if (embeddingGateway == null) {
            throw new VastCortexLLMUnavailableException(UNAVAILABLE);
        }
        return embeddingGateway.currentRuntime()
                .map(EmbeddingRuntime::embeddingModel)
                .orElseThrow(() -> new VastCortexLLMUnavailableException(UNAVAILABLE));
    }

    private static List<String> split(String text, EmbeddingModel model) {
        List<String> paragraphs = paragraphs(text);
        if (paragraphs.isEmpty()) {
            return List.of();
        }
        float[][] vectors = new float[paragraphs.size()][];
        for (int i = 0; i < paragraphs.size(); i++) {
            vectors[i] = model.embed(paragraphs.get(i));
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder buffer = new StringBuilder(paragraphs.get(0));
        for (int i = 1; i < paragraphs.size(); i++) {
            String next = paragraphs.get(i);
            boolean similar = cosine(vectors[i - 1], vectors[i]) >= ChunkPresetLimits.SEMANTIC_MERGE_MIN_COSINE;
            boolean fits = buffer.length() + 2 + next.length() <= ChunkPresetLimits.MAX_CHUNK_CHARS;
            if (similar && fits) {
                buffer.append("\n\n").append(next);
            } else {
                chunks.addAll(ChunkPresetTexts.capLength(buffer.toString()));
                buffer = new StringBuilder(next);
            }
        }
        chunks.addAll(ChunkPresetTexts.capLength(buffer.toString()));
        return chunks;
    }

    private static List<String> paragraphs(String text) {
        String[] parts = text.split("\\n\\s*\\n");
        List<String> out = new ArrayList<>();
        for (String part : parts) {
            if (part != null && !part.isBlank()) {
                out.add(part.trim());
            }
        }
        return out;
    }

    static double cosine(float[] left, float[] right) {
        if (left == null || right == null || left.length == 0 || left.length != right.length) {
            return 0d;
        }
        double dot = 0d;
        double leftNorm = 0d;
        double rightNorm = 0d;
        for (int i = 0; i < left.length; i++) {
            dot += left[i] * (double) right[i];
            leftNorm += left[i] * (double) left[i];
            rightNorm += right[i] * (double) right[i];
        }
        if (leftNorm == 0d || rightNorm == 0d) {
            return 0d;
        }
        return dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm));
    }
}
