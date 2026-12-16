package cn.com.vastbase.vastcortex.rag.corpus.ingest.preset;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * qa：问答前缀、Markdown 问答表、标题作问。未识别结构时只按长度封顶，不回退 general。
 */
public final class QaChunkPreset {

    private static final Pattern QUESTION_LINE = Pattern.compile(
            "^(?:Q|Question|问|问题)\\s*[:：]\\s*(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ANSWER_LINE = Pattern.compile(
            "^(?:A|Answer|答|答案)\\s*[:：]\\s*(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEADING_LINE = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");

    public List<Document> chunk(List<Document> sourceDocs) {
        return ChunkPresetTexts.each(sourceDocs, QaChunkPreset::split);
    }

    private static List<String> split(String text) {
        return ChunkPresetTexts.capStructuredOrLength(
                text, extractPairs(text), extractTables(text), extractHeadings(text));
    }

    private static List<String> extractPairs(String text) {
        String[] lines = text.split("\\n", -1);
        List<String> chunks = new ArrayList<>();
        String question = null;
        StringBuilder answer = null;
        boolean inAnswer = false;
        for (String raw : lines) {
            String line = raw == null ? "" : raw.trim();
            Matcher questionMatcher = QUESTION_LINE.matcher(line);
            Matcher answerMatcher = ANSWER_LINE.matcher(line);
            if (questionMatcher.matches()) {
                flushPair(chunks, question, answer);
                question = questionMatcher.group(1).trim();
                answer = null;
                inAnswer = false;
            } else if (answerMatcher.matches() && question != null) {
                answer = new StringBuilder(answerMatcher.group(1).trim());
                inAnswer = true;
            } else if (question != null && !line.isEmpty()) {
                if (inAnswer) {
                    if (answer == null) {
                        answer = new StringBuilder();
                    }
                    if (!answer.isEmpty()) {
                        answer.append('\n');
                    }
                    answer.append(line);
                } else {
                    if (!question.isEmpty()) {
                        question = question + "\n" + line;
                    } else {
                        question = line;
                    }
                }
            }
        }
        flushPair(chunks, question, answer);
        return chunks;
    }

    private static void flushPair(List<String> chunks, String question, StringBuilder answer) {
        if (question == null || question.isBlank()) {
            return;
        }
        if (answer == null || answer.toString().isBlank()) {
            return;
        }
        chunks.add("Q: " + question.trim() + "\nA: " + answer.toString().trim());
    }

    private static List<String> extractTables(String text) {
        String[] lines = text.split("\\n", -1);
        List<String> chunks = new ArrayList<>();
        int index = 0;
        while (index < lines.length) {
            if (!isTableRow(lines[index])) {
                index++;
                continue;
            }
            List<String> block = new ArrayList<>();
            while (index < lines.length && isTableRow(lines[index])) {
                block.add(lines[index].trim());
                index++;
            }
            chunks.addAll(rowsOf(block));
        }
        return chunks;
    }

    private static List<String> rowsOf(List<String> block) {
        if (block.size() < 3) {
            return List.of();
        }
        List<String> header = cells(block.get(0));
        int questionIndex = indexOf(header, true);
        int answerIndex = indexOf(header, false);
        if (questionIndex < 0 || answerIndex < 0 || questionIndex == answerIndex) {
            return List.of();
        }
        List<String> chunks = new ArrayList<>();
        for (int i = 2; i < block.size(); i++) {
            if (isSeparatorRow(block.get(i))) {
                continue;
            }
            List<String> row = cells(block.get(i));
            String question = cellAt(row, questionIndex);
            String answer = cellAt(row, answerIndex);
            if (question.isEmpty() || answer.isEmpty()) {
                continue;
            }
            chunks.add("Q: " + question + "\nA: " + answer);
        }
        return chunks;
    }

    private static List<String> extractHeadings(String text) {
        String[] lines = text.split("\\n", -1);
        List<String> chunks = new ArrayList<>();
        String title = null;
        StringBuilder body = null;
        for (String raw : lines) {
            Matcher matcher = HEADING_LINE.matcher(raw.trim());
            if (matcher.matches()) {
                flushHeading(chunks, title, body);
                title = matcher.group(2).trim();
                body = new StringBuilder();
            } else if (title != null) {
                if (body == null) {
                    body = new StringBuilder();
                }
                if (!body.isEmpty()) {
                    body.append('\n');
                }
                body.append(raw);
            }
        }
        flushHeading(chunks, title, body);
        return chunks;
    }

    private static void flushHeading(List<String> chunks, String title, StringBuilder body) {
        if (title == null || title.isBlank() || body == null || body.toString().isBlank()) {
            return;
        }
        chunks.add("Q: " + title.trim() + "\nA: " + body.toString().trim());
    }

    private static boolean isTableRow(String line) {
        if (line == null) {
            return false;
        }
        String trimmed = line.trim();
        return trimmed.startsWith("|") && trimmed.indexOf('|', 1) > 0;
    }

    private static boolean isSeparatorRow(String line) {
        String trimmed = line.replace("|", "").trim();
        if (trimmed.isEmpty()) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c != '-' && c != ':' && c != ' ') {
                return false;
            }
        }
        return true;
    }

    private static List<String> cells(String line) {
        String[] raw = line.split("\\|", -1);
        List<String> cells = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            if (i == 0 && raw[i].isBlank()) {
                continue;
            }
            if (i == raw.length - 1 && raw[i].isBlank()) {
                continue;
            }
            cells.add(raw[i].trim());
        }
        return cells;
    }

    private static int indexOf(List<String> header, boolean question) {
        for (int i = 0; i < header.size(); i++) {
            if (question ? isQuestionHeader(header.get(i)) : isAnswerHeader(header.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isQuestionHeader(String cell) {
        String normalized = cell.trim().toLowerCase();
        return normalized.equals("q")
                || normalized.equals("question")
                || normalized.equals("问")
                || normalized.contains("问题");
    }

    private static boolean isAnswerHeader(String cell) {
        String normalized = cell.trim().toLowerCase();
        return normalized.equals("a")
                || normalized.equals("answer")
                || normalized.equals("答")
                || normalized.contains("答案");
    }

    private static String cellAt(List<String> row, int index) {
        if (index < 0 || index >= row.size()) {
            return "";
        }
        return row.get(index).trim();
    }
}
