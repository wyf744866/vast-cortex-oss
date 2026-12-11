package cn.com.vastbase.vastcortex.rag.corpus.bundled.manual;

import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManualPdfLoaderTest {

    // ---- buildSections 纯逻辑（不依赖 PDF）----

    @Test
    void buildSectionsSortsAndSplitsAdjacent() {
        List<StructuredPdfLoader.OutlineEntry> entries = List.of(
                new StructuredPdfLoader.OutlineEntry("c", 12),
                new StructuredPdfLoader.OutlineEntry("a", 5),
                new StructuredPdfLoader.OutlineEntry("b", 8));
        List<StructuredPdfLoader.Section> sections = StructuredPdfLoader.buildSections(entries, 20);
        assertEquals(3, sections.size());
        assertEquals(new StructuredPdfLoader.Section("a", 5, 8), sections.get(0));
        assertEquals(new StructuredPdfLoader.Section("b", 8, 12), sections.get(1));
        assertEquals(new StructuredPdfLoader.Section("c", 12, 20), sections.get(2));
    }

    @Test
    void buildSectionsDedupesSamePageKeepingFirst() {
        List<StructuredPdfLoader.OutlineEntry> entries = List.of(
                new StructuredPdfLoader.OutlineEntry("a", 5),
                new StructuredPdfLoader.OutlineEntry("dup", 5),
                new StructuredPdfLoader.OutlineEntry("b", 8));
        List<StructuredPdfLoader.Section> sections = StructuredPdfLoader.buildSections(entries, 10);
        assertEquals(2, sections.size());
        assertEquals(new StructuredPdfLoader.Section("a", 5, 8), sections.get(0));
        assertEquals(new StructuredPdfLoader.Section("b", 8, 10), sections.get(1));
    }

    @Test
    void buildSectionsEmptyOrInvalidReturnsEmpty() {
        assertTrue(StructuredPdfLoader.buildSections(List.of(), 10).isEmpty());
        assertTrue(StructuredPdfLoader.buildSections(
                List.of(new StructuredPdfLoader.OutlineEntry("neg", -1),
                        new StructuredPdfLoader.OutlineEntry("oob", 99)), 10).isEmpty());
    }

    @Test
    void buildSectionsClampsOutOfRange() {
        List<StructuredPdfLoader.OutlineEntry> entries = List.of(
                new StructuredPdfLoader.OutlineEntry("a", 5),
                new StructuredPdfLoader.OutlineEntry("oob", 15));
        List<StructuredPdfLoader.Section> sections = StructuredPdfLoader.buildSections(entries, 10);
        assertEquals(1, sections.size());
        assertEquals(new StructuredPdfLoader.Section("a", 5, 10), sections.get(0));
    }

    // ---- 无 outline 降级集成测（真 PDF，仅 ASCII 内容）----

    @Test
    void fallbackProducesSingleDocWithFullMetadata(@TempDir Path tmp) throws IOException {
        Path versionDir = tmp.resolve("manual").resolve("3.0.9");
        Files.createDirectories(versionDir);
        writePdf(versionDir, "兼容性手册.pdf", List.of(
                "Compatibility Guide intro",
                "Chapter body content more body"), List.of());

        ManualPdfLoader loader = new ManualPdfLoader(new ManualTextCleaner(new RagProperties()));
        List<Document> docs = loader.load(tmp);

        assertEquals(1, docs.size());
        Document doc = docs.get(0);
        Map<String, Object> meta = doc.getMetadata();
        assertEquals("3.0.9", meta.get("target_version"));
        assertEquals("compat", meta.get("doc_type"));
        assertEquals("兼容性手册.pdf", meta.get("file"));
        assertEquals("full", meta.get("section_title"));
        assertFalse(meta.containsKey("corpus"));
        assertTrue(doc.getText().contains("body content"));
    }

    // ---- 有 outline：书签分段 + 跳过文首 + metadata ----

    @Test
    void outlineSplitsSectionsAndSkipsFrontMatter(@TempDir Path tmp) throws IOException {
        Path versionDir = tmp.resolve("manual").resolve("3.0.9");
        Files.createDirectories(versionDir);
        // page0 封面（无书签）；page1=Chapter A；page2=Chapter B
        writePdf(versionDir, "参考指南.pdf", List.of(
                "FRONT MATTER COVER",
                "Chapter A body alpha",
                "Chapter B body beta"), List.of(
                new Bookmark("Chapter A", 1),
                new Bookmark("Chapter B", 2)));

        ManualPdfLoader loader = new ManualPdfLoader(new ManualTextCleaner(new RagProperties()));
        List<Document> docs = loader.load(tmp);

        assertEquals(2, docs.size());
        assertEquals("Chapter A", docs.get(0).getMetadata().get("section_title"));
        assertEquals(2, docs.get(0).getMetadata().get("page_start"));
        assertEquals(2, docs.get(0).getMetadata().get("page_end"));
        assertTrue(docs.get(0).getText().contains("alpha"));
        assertFalse(docs.get(0).getText().contains("FRONT MATTER"));

        assertEquals("Chapter B", docs.get(1).getMetadata().get("section_title"));
        assertEquals(3, docs.get(1).getMetadata().get("page_start"));
        assertEquals(3, docs.get(1).getMetadata().get("page_end"));
        assertTrue(docs.get(1).getText().contains("beta"));
        assertEquals("reference", docs.get(0).getMetadata().get("doc_type"));
        assertFalse(docs.get(0).getMetadata().containsKey("corpus"));
    }

    @Test
    void loadSkipsHiddenVersionDirAndTempPdf(@TempDir Path tmp) throws IOException {
        Path hiddenVersion = tmp.resolve("manual").resolve(".hidden");
        Files.createDirectories(hiddenVersion);
        writePdf(hiddenVersion, "secret.pdf", List.of("hidden"), List.of());

        Path versionDir = tmp.resolve("manual").resolve("3.0.9");
        Files.createDirectories(versionDir);
        writePdf(versionDir, "good.pdf", List.of("visible body"), List.of());
        writePdf(versionDir, "~$temp.pdf", List.of("temp"), List.of());

        ManualPdfLoader loader = new ManualPdfLoader(new ManualTextCleaner(new RagProperties()));
        List<Document> docs = loader.load(tmp);

        assertEquals(1, docs.size());
        assertEquals("good.pdf", docs.get(0).getMetadata().get("file"));
    }

    private record Bookmark(String title, int pageIndex) {
    }

    private static void writePdf(Path dir, String fileName, List<String> pageTexts, List<Bookmark> bookmarks)
            throws IOException {
        try (PDDocument doc = new PDDocument()) {
            List<PDPage> pages = new ArrayList<>();
            for (String pageText : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                pages.add(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.setLeading(15f);
                    cs.newLineAtOffset(50, 700);
                    for (String line : pageText.split("\n")) {
                        cs.showText(line);
                        cs.newLine();
                    }
                    cs.endText();
                }
            }
            if (!bookmarks.isEmpty()) {
                PDDocumentOutline outline = new PDDocumentOutline();
                doc.getDocumentCatalog().setDocumentOutline(outline);
                for (Bookmark bookmark : bookmarks) {
                    PDOutlineItem item = new PDOutlineItem();
                    item.setTitle(bookmark.title());
                    item.setDestination(pages.get(bookmark.pageIndex()));
                    outline.addLast(item);
                }
            }
            doc.save(dir.resolve(fileName).toFile());
        }
    }
}
