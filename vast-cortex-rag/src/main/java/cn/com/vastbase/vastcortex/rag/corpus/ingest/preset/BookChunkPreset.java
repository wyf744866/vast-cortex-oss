package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * book：按 Markdown 标题层级合并小节。子节可并入当前章，不跨同级或更高级标题。
 */
public final class BookChunkPreset {

    private static final Pattern HEADING_LINE = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");

    public List<Document> chunk(List<Document> sourceDocs) {
        return ChunkPresetTexts.each(sourceDocs, BookChunkPreset::split);
    }

    private static List<String> split(String text) {
        List<Section> sections = parseSections(text);
        if (sections.isEmpty()) {
            return List.of();
        }
        if (!hasHeading(sections)) {
            return ChunkPresetTexts.capLength(text);
        }
        return merge(sections);
    }

    private static boolean hasHeading(List<Section> sections) {
        return sections.stream().anyMatch(section -> !section.heading.isEmpty());
    }

    private static List<Section> parseSections(String text) {
        String[] lines = text.split("\\n", -1);
        List<Section> sections = new ArrayList<>();
        int level = 0;
        String heading = "";
        StringBuilder body = new StringBuilder();
        boolean seenHeading = false;
        for (String raw : lines) {
            Matcher matcher = HEADING_LINE.matcher(raw.trim());
            if (matcher.matches()) {
                if (seenHeading || !body.isEmpty()) {
                    sections.add(new Section(level, heading, body.toString().trim()));
                }
                seenHeading = true;
                level = matcher.group(1).length();
                heading = matcher.group(2).trim();
                body = new StringBuilder();
            } else {
                if (!body.isEmpty()) {
                    body.append('\n');
                }
                body.append(raw);
            }
        }
        if (seenHeading || !body.isEmpty()) {
            sections.add(new Section(seenHeading ? level : 0, heading, body.toString().trim()));
        }
        return sections;
    }

    private static List<String> merge(List<Section> sections) {
        List<String> chunks = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();
        int rootLevel = -1;
        for (Section section : sections) {
            String block = format(section);
            if (block.isBlank()) {
                continue;
            }
            boolean canMerge = rootLevel >= 0
                    && section.level > rootLevel
                    && buffer.length() + 2 + block.length() <= ChunkPresetLimits.MAX_CHUNK_CHARS;
            if (buffer.isEmpty()) {
                buffer.append(block);
                rootLevel = section.level == 0 ? 1 : section.level;
            } else if (canMerge) {
                buffer.append("\n\n").append(block);
            } else {
                chunks.addAll(ChunkPresetTexts.capLength(buffer.toString()));
                buffer = new StringBuilder(block);
                rootLevel = section.level == 0 ? 1 : section.level;
            }
        }
        if (!buffer.isEmpty()) {
            chunks.addAll(ChunkPresetTexts.capLength(buffer.toString()));
        }
        return chunks;
    }

    private static String format(Section section) {
        if (section.heading.isEmpty()) {
            return section.body;
        }
        int marks = Math.max(section.level, 1);
        StringBuilder heading = new StringBuilder();
        for (int i = 0; i < marks; i++) {
            heading.append('#');
        }
        heading.append(' ').append(section.heading);
        if (section.body.isEmpty()) {
            return heading.toString();
        }
        return heading + "\n" + section.body;
    }

    private record Section(int level, String heading, String body) {
    }
}
