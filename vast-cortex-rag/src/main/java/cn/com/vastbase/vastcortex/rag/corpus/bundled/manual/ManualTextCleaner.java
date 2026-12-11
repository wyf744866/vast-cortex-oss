package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 手册文本清洗（确定性，可单测）。对 {@link ManualPdfLoader} 按页 extract 出的页文本做后处理：
 * 删独立页码行 / 罗马页码行、删 TOC 点引线行、压缩空白；并提供 TOC 整页判定与页眉页脚模板投票。
 * <p>纯函数语义：单页输入 → 单页输出；页眉页脚模板由 {@link #buildHeaderFooterTemplate} 跨页统计后，
 * 经 {@link #stripHeaderFooter} 应用到各页。阈值取自 {@link RagProperties.Ingest.Manual}。
 */
@Component
public class ManualTextCleaner {

    /** TOC 点引线行：含「点（可选空白）×3 以上 + 数字」结尾，覆盖 `. . . 12` 与 `...12`，但要求行尾带数字以避免误伤正文省略号。 */
    private static final Pattern TOC_LEADER_PATTERN = Pattern.compile("(?:\\.\\s*){3,}\\s*\\d+\\s*$");
    private static final Pattern PAGE_NUMBER_PATTERN = Pattern.compile("^\\s*\\d+\\s*$");
    private static final Pattern ROMAN_PAGE_NUMBER_PATTERN = Pattern.compile("^\\s*[ivxlcdm]+\\s*$", Pattern.CASE_INSENSITIVE);

    /** 页眉页脚投票的最低绝对频次，防止小样本误判。 */
    private static final int HEADER_FOOTER_MIN_HITS = 2;

    private final double headerFooterMinRatio;
    private final double tocLineRatioThreshold;

    public ManualTextCleaner(RagProperties properties) {
        RagProperties.Ingest.Manual manual = properties.getIngest().getManual();
        this.headerFooterMinRatio = manual.getHeaderFooterMinRatio();
        this.tocLineRatioThreshold = manual.getTocLineRatioThreshold();
    }

    /** 单页清洗：删页码 / TOC 引线行，压缩连续空行，trim 首尾。 */
    public String cleanPage(String pageText) {
        if (pageText == null || pageText.isBlank()) {
            return "";
        }
        String[] lines = pageText.split("\\R", -1);
        List<String> kept = new ArrayList<>();
        boolean lastBlank = true;
        for (String raw : lines) {
            String line = raw.strip();
            if (isPageNumberLine(line) || isTocLeaderLine(line)) {
                continue;
            }
            boolean blank = line.isEmpty();
            if (blank && lastBlank) {
                continue;
            }
            kept.add(line);
            lastBlank = blank;
        }
        while (!kept.isEmpty() && kept.get(kept.size() - 1).isEmpty()) {
            kept.remove(kept.size() - 1);
        }
        return String.join("\n", kept);
    }

    /** 整页是否以 TOC 点引线行为主（占比 ≥ 阈值），用于无 outline 时整页丢弃。 */
    public boolean isTocPage(String pageText) {
        if (pageText == null || pageText.isBlank()) {
            return false;
        }
        String[] lines = pageText.split("\\R", -1);
        int total = 0;
        int leaders = 0;
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty()) {
                continue;
            }
            total++;
            if (isTocLeaderLine(line)) {
                leaders++;
            }
        }
        if (total == 0) {
            return false;
        }
        return (double) leaders / total >= tocLineRatioThreshold;
    }

    /**
     * 页眉页脚模板：对每页取首/末非空行，频次 ≥ {@code max(HEADER_FOOTER_MIN_HITS, ceil(nPages * ratio))}
     * 的行入模板。宁少删（ratio 偏高），避免误伤唯一章节标题。
     */
    public Set<String> buildHeaderFooterTemplate(List<String> pages) {
        if (pages == null || pages.isEmpty()) {
            return Set.of();
        }
        Map<String, Integer> counts = new HashMap<>();
        for (String page : pages) {
            acceptHeaderFooterVote(page, counts);
        }
        return finishHeaderFooterTemplate(counts, pages.size());
    }

    /**
     * 流式投票：只累计首/末非空行频次，不保留整页文本（大 PDF 第一趟扫描用）。
     */
    public void acceptHeaderFooterVote(String pageText, Map<String, Integer> counts) {
        if (pageText == null || pageText.isBlank() || counts == null) {
            return;
        }
        String[] lines = pageText.split("\\R", -1);
        String first = firstNonBlank(lines);
        String last = lastNonBlank(lines);
        if (first != null) {
            counts.merge(first, 1, Integer::sum);
        }
        if (last != null && !last.equals(first)) {
            counts.merge(last, 1, Integer::sum);
        }
    }

    /** 按已累计票数收口模板；{@code pageCount} 为参与投票的页数（含空白页，与阈值分母一致）。 */
    public Set<String> finishHeaderFooterTemplate(Map<String, Integer> counts, int pageCount) {
        Set<String> template = new HashSet<>();
        if (counts == null || counts.isEmpty() || pageCount <= 0) {
            return template;
        }
        int threshold = Math.max(HEADER_FOOTER_MIN_HITS, (int) Math.ceil(pageCount * headerFooterMinRatio));
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() >= threshold) {
                template.add(entry.getKey());
            }
        }
        return template;
    }

    /** 从单页剥离页眉页脚模板行（仅删与模板完全匹配的行，宁少删）。 */
    public String stripHeaderFooter(String pageText, Set<String> template) {
        if (pageText == null) {
            return "";
        }
        if (template == null || template.isEmpty()) {
            return pageText;
        }
        String[] lines = pageText.split("\\R", -1);
        List<String> kept = new ArrayList<>();
        for (String raw : lines) {
            if (!template.contains(raw.strip())) {
                kept.add(raw);
            }
        }
        return String.join("\n", kept);
    }

    private static boolean isPageNumberLine(String line) {
        if (line.isEmpty()) {
            return false;
        }
        return PAGE_NUMBER_PATTERN.matcher(line).matches()
                || ROMAN_PAGE_NUMBER_PATTERN.matcher(line).matches();
    }

    private static boolean isTocLeaderLine(String line) {
        return TOC_LEADER_PATTERN.matcher(line).find();
    }

    private static String firstNonBlank(String[] lines) {
        for (String raw : lines) {
            String line = raw.strip();
            if (!line.isEmpty()) {
                return line;
            }
        }
        return null;
    }

    private static String lastNonBlank(String[] lines) {
        for (int i = lines.length - 1; i >= 0; i--) {
            String line = lines[i].strip();
            if (!line.isEmpty()) {
                return line;
            }
        }
        return null;
    }
}
