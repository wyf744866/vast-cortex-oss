package cn.com.vastbase.vastcortex.rag.corpus.bundled.rule;

import cn.com.vastbase.vastcortex.common.model.SourceDbType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 始终在线的规则精确索引：key = sourceDb + '\\0' + normalizedSourceSyntax。
 */
@Component
public class RuleExactIndex {

    private static final String SEP = "\0";
    private static final String HEADING_PREFIX = "### ";

    private final Map<String, List<String>> byKey = new LinkedHashMap<>();

    public void loadFrom(Path convertRuleDir) throws IOException {
        byKey.clear();
        if (convertRuleDir == null || !Files.isDirectory(convertRuleDir)) {
            return;
        }
        try (Stream<Path> paths = Files.list(convertRuleDir)) {
            List<Path> files = paths.filter(p -> p.getFileName().toString().endsWith(".md")).sorted().toList();
            for (Path file : files) {
                String sourceDb = SourceDbType.inferFromFileName(file.getFileName().toString());
                if (sourceDb.isEmpty()) {
                    continue;
                }
                parseFile(file, sourceDb);
            }
        }
    }

    public int size() {
        return byKey.size();
    }

    public List<String> lookup(String keyword, String sourceDbType) {
        String db = SourceDbType.normalizeValue(sourceDbType);
        if (db.isEmpty() || keyword == null || keyword.isBlank()) {
            return List.of();
        }
        String key = db + SEP + RuleSyntaxNormalizer.normalize(keyword);
        List<String> hits = byKey.get(key);
        if (hits == null || hits.isEmpty()) {
            return List.of();
        }
        return List.copyOf(hits);
    }

    private void parseFile(Path file, String sourceDb) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        StringBuilder block = null;
        String sourceSyntax = null;
        for (String line : lines) {
            if (line.startsWith(HEADING_PREFIX)) {
                flushBlock(sourceDb, sourceSyntax, block);
                block = new StringBuilder();
                block.append(line).append('\n');
                sourceSyntax = extractSourceSyntax(line);
                continue;
            }
            if (block != null) {
                block.append(line).append('\n');
                // 正文「源语法」优先于标题（标题常带说明后缀）
                String fromField = extractSourceField(line);
                if (fromField != null) {
                    sourceSyntax = fromField;
                }
            }
        }
        flushBlock(sourceDb, sourceSyntax, block);
    }

    private void flushBlock(String sourceDb, String sourceSyntax, StringBuilder block) {
        if (block == null || sourceSyntax == null || sourceSyntax.isBlank()) {
            return;
        }
        String norm = RuleSyntaxNormalizer.normalize(sourceSyntax);
        if (norm.isEmpty()) {
            return;
        }
        String key = sourceDb + SEP + norm;
        byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(block.toString().trim());
    }

    /**
     * 标题形态：{@code ### [分类] `src` → ...} 或 {@code ### [分类] SRC → TGT}
     */
    static String extractSourceSyntax(String headingLine) {
        String body = headingLine.substring(HEADING_PREFIX.length()).trim();
        int arrow = body.indexOf('→');
        if (arrow < 0) {
            arrow = body.indexOf("->");
        }
        if (arrow < 0) {
            return null;
        }
        String left = body.substring(0, arrow).trim();
        int bracket = left.lastIndexOf(']');
        if (bracket >= 0 && bracket + 1 < left.length()) {
            left = left.substring(bracket + 1).trim();
        }
        if (left.startsWith("`")) {
            int end = left.indexOf('`', 1);
            if (end > 1) {
                left = left.substring(1, end);
            }
        } else {
            left = takeLeadingSyntaxToken(left);
        }
        return left.isBlank() ? null : left;
    }

    static String extractSourceField(String line) {
        String trimmed = line.trim();
        if (!trimmed.startsWith("- **源语法**:") && !trimmed.startsWith("- **源语法**：")) {
            return null;
        }
        int colon = trimmed.indexOf(':');
        if (colon < 0) {
            colon = trimmed.indexOf('：');
        }
        if (colon < 0 || colon + 1 >= trimmed.length()) {
            return null;
        }
        String v = trimmed.substring(colon + 1).trim();
        if (v.startsWith("`")) {
            int end = v.indexOf('`', 1);
            if (end > 1) {
                return v.substring(1, end);
            }
        }
        String token = takeLeadingSyntaxToken(v);
        return token.isBlank() ? null : token;
    }

    /** 取首段语法 token，去掉「精度在…」等中文说明后缀。 */
    static String takeLeadingSyntaxToken(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw.trim();
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c) || (c >= 0x4E00 && c <= 0x9FFF)) {
                break;
            }
            i++;
        }
        return s.substring(0, i).trim();
    }
}
