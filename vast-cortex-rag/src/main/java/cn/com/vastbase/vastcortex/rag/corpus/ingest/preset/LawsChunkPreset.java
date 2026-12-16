package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * laws：按「第N条」切条，并带上当前 Markdown 标题。无条文时按标题切开，再按长度封顶。
 */
public final class LawsChunkPreset {

    private static final Pattern ARTICLE_LINE = Pattern.compile(
            "^第[0-9零一二三四五六七八九十百千万]+条.*");
    private static final Pattern HEADING_LINE = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");

    public List<Document> chunk(List<Document> sourceDocs) {
        return ChunkPresetTexts.each(sourceDocs, LawsChunkPreset::split);
    }

    private static List<String> split(String text) {
        return ChunkPresetTexts.capStructuredOrLength(text, extractArticles(text), headingSections(text));
    }

    private static List<String> extractArticles(String text) {
        String[] lines = text.split("\\n", -1);
        List<Heading> stack = new ArrayList<>();
        List<String> chunks = new ArrayList<>();
        StringBuilder article = null;
        String context = "";
        boolean sawArticle = false;
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            if (line.isEmpty()) {
                if (article != null) {
                    article.append('\n');
                }
                continue;
            }
            Matcher heading = HEADING_LINE.matcher(line);
            if (heading.matches()) {
                article = flush(chunks, context, article);
                pushHeading(stack, heading.group(1).length(), heading.group(2).trim());
                context = headingContext(stack);
                continue;
            }
            if (ARTICLE_LINE.matcher(line).matches()) {
                article = flush(chunks, context, article);
                sawArticle = true;
                article = new StringBuilder(line);
                continue;
            }
            if (article != null) {
                article.append('\n').append(line);
            }
        }
        flush(chunks, context, article);
        if (!sawArticle) {
            return List.of();
        }
        return chunks;
    }

    private static StringBuilder flush(List<String> chunks, String context, StringBuilder article) {
        if (article == null) {
            return null;
        }
        String body = article.toString().trim();
        if (!body.isEmpty()) {
            if (context == null || context.isBlank()) {
                chunks.add(body);
            } else {
                chunks.add(context + "\n" + body);
            }
        }
        return null;
    }

    private static void pushHeading(List<Heading> stack, int level, String title) {
        while (!stack.isEmpty() && stack.get(stack.size() - 1).level >= level) {
            stack.remove(stack.size() - 1);
        }
        stack.add(new Heading(level, title));
    }

    private static String headingContext(List<Heading> stack) {
        StringBuilder out = new StringBuilder();
        for (Heading heading : stack) {
            if (!out.isEmpty()) {
                out.append('\n');
            }
            out.append(heading.title);
        }
        return out.toString();
    }

    private static List<String> headingSections(String text) {
        String[] lines = text.split("\\n", -1);
        List<String> chunks = new ArrayList<>();
        String title = null;
        StringBuilder body = null;
        boolean saw = false;
        for (String raw : lines) {
            Matcher heading = HEADING_LINE.matcher(raw.trim());
            if (heading.matches()) {
                flushHeading(chunks, title, body);
                saw = true;
                title = heading.group(2).trim();
                body = new StringBuilder();
            } else if (title != null) {
                if (!body.isEmpty()) {
                    body.append('\n');
                }
                body.append(raw);
            }
        }
        flushHeading(chunks, title, body);
        if (!saw) {
            return List.of();
        }
        return chunks;
    }

    private static void flushHeading(List<String> chunks, String title, StringBuilder body) {
        if (title == null || title.isBlank()) {
            return;
        }
        String text = body == null ? "" : body.toString().trim();
        if (text.isEmpty()) {
            chunks.add(title);
            return;
        }
        chunks.add(title + "\n" + text);
    }

    private record Heading(int level, String title) {
    }
}
