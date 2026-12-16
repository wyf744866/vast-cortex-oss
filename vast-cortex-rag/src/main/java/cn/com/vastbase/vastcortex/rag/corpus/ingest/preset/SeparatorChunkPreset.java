package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * separator：遇到分隔符必切，短块不并回；单段超过长度上限再切开。
 */
public final class SeparatorChunkPreset {

    public List<Document> chunk(List<Document> sourceDocs) {
        return ChunkPresetTexts.each(sourceDocs, SeparatorChunkPreset::split);
    }

    private static List<String> split(String text) {
        String delimiter = ChunkPresetLimits.SEPARATOR_DELIMITER;
        String[] parts = text.split(Pattern.quote(delimiter), -1);
        List<String> pieces = new ArrayList<>();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            pieces.addAll(ChunkPresetTexts.capLength(part));
        }
        return pieces;
    }
}
