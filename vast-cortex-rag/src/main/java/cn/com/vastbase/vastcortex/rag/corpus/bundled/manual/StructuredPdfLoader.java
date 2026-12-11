package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 结构化 PDF 加载：outline 章切 + {@link ManualTextCleaner} 清洗；供 manual 使用。
 */
public final class StructuredPdfLoader {

    private static final Logger log = LoggerFactory.getLogger(StructuredPdfLoader.class);

    /** 无 outline 时整本文档的 section_title 占位。 */
    private static final String FULL_DOC_SECTION_TITLE = "full";

    private StructuredPdfLoader() {
    }

    public static List<Document> loadPdf(Path pdf, Map<String, Object> baseMeta, ManualTextCleaner cleaner)
            throws IOException {
        try (PDDocument doc = Loader.loadPDF(pdf.toFile())) {
            PDFTextStripper stripper = newStripper();
            int pageCount = doc.getNumberOfPages();
            List<Section> sections = buildSections(parseOutlineSafely(doc, pdf), pageCount);
            if (sections.isEmpty()) {
                return List.of(loadFallbackWholeDoc(doc, stripper, pageCount, baseMeta, cleaner));
            }
            int firstPage = sections.get(0).pageStart();
            List<String> cleanedPages = extractAndCleanPages(doc, stripper, firstPage, pageCount, cleaner);
            Set<String> headerFooter = buildHeaderFooterFromCleaned(cleanedPages, cleaner);
            List<Document> out = new ArrayList<>();
            for (Section section : sections) {
                int start = Math.max(section.pageStart(), firstPage);
                int end = Math.min(section.pageEnd(), pageCount);
                if (start >= end) {
                    continue;
                }
                String text = joinStrippedPages(cleanedPages, firstPage, start, end, headerFooter, cleaner);
                if (text.isBlank()) {
                    continue;
                }
                Map<String, Object> meta = new HashMap<>(baseMeta);
                meta.put("section_title", section.title() == null ? "" : section.title());
                meta.put("page_start", start + 1);
                meta.put("page_end", end);
                out.add(new Document(text, meta));
            }
            if (out.isEmpty()) {
                log.warn("Outline sections empty after clean for {}, falling back to whole-doc", pdf.getFileName());
                return List.of(loadFallbackWholeDoc(doc, stripper, pageCount, baseMeta, cleaner));
            }
            return out;
        }
    }

    public static String inferDocType(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.contains("兼容")) {
            return "compat";
        }
        if (lower.contains("参考")) {
            return "reference";
        }
        if (lower.contains("管理")) {
            return "admin";
        }
        if (lower.contains("安装") || lower.contains("升级")) {
            return "install";
        }
        if (lower.contains("操作") || lower.contains("用户")) {
            return "user_guide";
        }
        if (lower.contains("白皮书")) {
            return "whitepaper";
        }
        if (lower.contains("部署") || lower.contains("容器")) {
            return "deploy";
        }
        if (lower.contains("集群")) {
            return "cluster";
        }
        return "other";
    }

    static List<Section> buildSections(List<OutlineEntry> entries, int pageCount) {
        List<OutlineEntry> sorted = new ArrayList<>();
        for (OutlineEntry entry : entries) {
            if (entry.page() >= 0 && entry.page() < pageCount) {
                sorted.add(entry);
            }
        }
        if (sorted.isEmpty()) {
            return List.of();
        }
        sorted.sort(Comparator.comparingInt(OutlineEntry::page));
        List<OutlineEntry> deduped = new ArrayList<>();
        int lastPage = -1;
        for (OutlineEntry entry : sorted) {
            if (entry.page() != lastPage) {
                deduped.add(entry);
                lastPage = entry.page();
            }
        }
        List<Section> sections = new ArrayList<>();
        for (int i = 0; i < deduped.size(); i++) {
            int start = deduped.get(i).page();
            int end = (i + 1 < deduped.size()) ? deduped.get(i + 1).page() : pageCount;
            if (start < pageCount) {
                sections.add(new Section(deduped.get(i).title(), start, Math.max(start + 1, end)));
            }
        }
        return sections;
    }

    private static Document loadFallbackWholeDoc(
            PDDocument doc,
            PDFTextStripper stripper,
            int pageCount,
            Map<String, Object> baseMeta,
            ManualTextCleaner cleaner) throws IOException {
        List<String> cleanedPages = new ArrayList<>();
        for (int p = 0; p < pageCount; p++) {
            String raw = extractPage(doc, stripper, p);
            if (cleaner.isTocPage(raw)) {
                continue;
            }
            cleanedPages.add(cleaner.cleanPage(raw));
        }
        Set<String> headerFooter = buildHeaderFooterFromCleaned(cleanedPages, cleaner);
        String text = joinStrippedPages(cleanedPages, 0, 0, cleanedPages.size(), headerFooter, cleaner);
        Map<String, Object> meta = new HashMap<>(baseMeta);
        meta.put("section_title", FULL_DOC_SECTION_TITLE);
        return new Document(text, meta);
    }

    private static List<String> extractAndCleanPages(
            PDDocument doc,
            PDFTextStripper stripper,
            int fromPage,
            int pageCount,
            ManualTextCleaner cleaner) throws IOException {
        List<String> cleaned = new ArrayList<>(Math.max(0, pageCount - fromPage));
        for (int p = fromPage; p < pageCount; p++) {
            cleaned.add(cleaner.cleanPage(extractPage(doc, stripper, p)));
        }
        return cleaned;
    }

    private static Set<String> buildHeaderFooterFromCleaned(List<String> cleanedPages, ManualTextCleaner cleaner) {
        Map<String, Integer> votes = new HashMap<>();
        for (String page : cleanedPages) {
            cleaner.acceptHeaderFooterVote(page, votes);
        }
        return cleaner.finishHeaderFooterTemplate(votes, cleanedPages.size());
    }

    private static String joinStrippedPages(
            List<String> cleanedPages,
            int basePage,
            int start,
            int end,
            Set<String> headerFooter,
            ManualTextCleaner cleaner) {
        StringBuilder sb = new StringBuilder();
        for (int p = start; p < end; p++) {
            String stripped = cleaner.stripHeaderFooter(cleanedPages.get(p - basePage), headerFooter);
            if (!stripped.isBlank()) {
                sb.append(stripped).append('\n');
            }
        }
        return sb.toString().strip();
    }

    private static String extractPage(PDDocument doc, PDFTextStripper stripper, int pageIndex) throws IOException {
        stripper.setStartPage(pageIndex + 1);
        stripper.setEndPage(pageIndex + 1);
        return stripper.getText(doc);
    }

    private static PDFTextStripper newStripper() throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setSortByPosition(true);
        return stripper;
    }

    private static List<OutlineEntry> parseOutlineSafely(PDDocument doc, Path pdf) {
        try {
            return parseOutline(doc);
        } catch (IOException | RuntimeException e) {
            log.warn("Failed to parse PDF outline for {}, falling back to whole-doc clean: {}",
                    pdf.getFileName(), e.toString());
            return List.of();
        }
    }

    private static List<OutlineEntry> parseOutline(PDDocument doc) throws IOException {
        List<OutlineEntry> entries = new ArrayList<>();
        PDDocumentOutline outline = doc.getDocumentCatalog().getDocumentOutline();
        if (outline == null) {
            return entries;
        }
        walkOutline(outline, doc, entries);
        return entries;
    }

    private static void walkOutline(PDOutlineNode node, PDDocument doc, List<OutlineEntry> out) throws IOException {
        for (PDOutlineItem item : node.children()) {
            int page = resolvePage(item, doc);
            if (page >= 0 && page < doc.getNumberOfPages()) {
                out.add(new OutlineEntry(item.getTitle(), page));
            }
            walkOutline(item, doc, out);
        }
    }

    private static int resolvePage(PDOutlineItem item, PDDocument doc) {
        try {
            PDPage page = item.findDestinationPage(doc);
            if (page == null) {
                return -1;
            }
            return doc.getPages().indexOf(page);
        } catch (IOException e) {
            return -1;
        }
    }

    /** outline 条目：标题 + 0-based 起始页。 */
    public record OutlineEntry(String title, int page) {
    }

    /** 节：标题 + [pageStart, pageEnd) 0-based 半开区间。 */
    public record Section(String title, int pageStart, int pageEnd) {
    }
}
