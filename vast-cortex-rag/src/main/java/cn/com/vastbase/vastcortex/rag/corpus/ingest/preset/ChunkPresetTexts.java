package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 预设切块共用的长度封顶与文档回填。
 */
final class ChunkPresetTexts {

    private ChunkPresetTexts() {
    }

    static List<Document> each(List<Document> sourceDocs, TextSplitter splitter) {
        if (sourceDocs == null || sourceDocs.isEmpty()) {
            return List.of();
        }
        List<Document> out = new ArrayList<>();
        for (Document source : sourceDocs) {
            if (source == null) {
                continue;
            }
            String text = source.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            for (String piece : splitter.split(text)) {
                if (piece == null || piece.isBlank()) {
                    continue;
                }
                out.add(new Document(piece.trim(), copyMetadata(source)));
            }
        }
        return List.copyOf(out);
    }

    static List<String> capLength(String text) {
        return capLength(text, ChunkPresetLimits.MAX_CHUNK_CHARS);
    }

    static List<String> capLength(String text, int maxChars) {
        if (text == null) {
            return List.of();
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return List.of();
        }
        if (trimmed.length() <= maxChars) {
            return List.of(trimmed);
        }
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < trimmed.length()) {
            int end = Math.min(start + maxChars, trimmed.length());
            if (end < trimmed.length()) {
                int breakAt = lastBreak(trimmed, start, end);
                if (breakAt > start) {
                    end = breakAt;
                }
            }
            if (end <= start) {
                end = Math.min(start + maxChars, trimmed.length());
            }
            String piece = trimmed.substring(start, end).trim();
            if (!piece.isEmpty()) {
                out.add(piece);
            }
            start = end;
        }
        return List.copyOf(out);
    }

    static List<String> capPieces(List<String> pieces) {
        if (pieces == null || pieces.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String piece : pieces) {
            out.addAll(capLength(piece));
        }
        return List.copyOf(out);
    }

    /** 有结构化块则封顶返回，否则按全文长度封顶。 */
    static List<String> capStructuredOrLength(String text, List<String>... structured) {
        for (List<String> pieces : structured) {
            if (pieces != null && !pieces.isEmpty()) {
                return capPieces(pieces);
            }
        }
        return capLength(text);
    }

    @FunctionalInterface
    interface TextSplitter {
        List<String> split(String text);
    }

    private static int lastBreak(String text, int start, int end) {
        int floor = start + Math.max(1, (end - start) / 2);
        for (int i = end - 1; i >= floor; i--) {
            if (isBreak(text.charAt(i))) {
                return i + 1;
            }
        }
        return end;
    }

    private static boolean isBreak(char c) {
        return c == '\n' || c == '。' || c == '；' || c == ';' || c == '！' || c == '？' || c == '.';
    }

    private static Map<String, Object> copyMetadata(Document source) {
        Map<String, Object> metadata = source.getMetadata();
        if (metadata == null || metadata.isEmpty()) {
            return new HashMap<>();
        }
        return new HashMap<>(metadata);
    }
}
