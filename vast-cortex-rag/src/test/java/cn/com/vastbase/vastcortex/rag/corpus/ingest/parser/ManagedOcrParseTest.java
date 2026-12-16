package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGatewayConstants;
import cn.com.vastbase.vastcortex.llm.support.OcrUpstreamSupport;
import cn.com.vastbase.vastcortex.rag.corpus.CorpusDocumentH2Support;
import cn.com.vastbase.vastcortex.rag.corpus.entity.CorpusDocumentRecord;
import cn.com.vastbase.vastcortex.rag.corpus.mapper.CorpusDocumentMapper;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDocumentStatus;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentLedgerService;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDocumentParseService;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorStoreJdbcHelper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 扫描 PDF / 图片走系统 OCR；未配置时失败隔离，有文本层的 PDF 不依赖 OCR。
 */
class ManagedOcrParseTest {

    @TempDir
    Path tempDir;

    private CorpusKey corpusKey;
    private Path corpusDir;
    private CorpusDocumentMapper mapper;
    private CorpusDocumentLedgerService ledger;
    private OcrGateway ocrGateway;

    @BeforeEach
    void setUp() throws Exception {
        corpusKey = CorpusKey.of("demo_kb");
        corpusDir = tempDir.resolve("demo_kb");
        Files.createDirectories(corpusDir);
        DataSource dataSource = CorpusDocumentH2Support.dataSource("ocr");
        mapper = CorpusDocumentH2Support.mapper(dataSource);
        VectorStoreJdbcHelper jdbcHelper = mock(VectorStoreJdbcHelper.class);
        ledger = new CorpusDocumentLedgerService(mapper, new CorpusFileStore(), jdbcHelper);
        ocrGateway = mock(OcrGateway.class);
    }

    @Test
    void textPdfParsesWithoutOcr() throws Exception {
        when(ocrGateway.available()).thenReturn(false);
        writeTextPdf(corpusDir.resolve("guide.pdf"), "Hello searchable pdf text layer content");
        CorpusDocumentRecord row = insertParsing("guide.pdf");

        service().executeParse(corpusKey, corpusDir, row.getId(), false);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), after.getStatus());
        assertTrue(Files.readString(corpusDir.resolve(after.getParsedPath())).contains("Hello searchable"));
        verify(ocrGateway, never()).recognize(any());
    }

    @Test
    void scannedPdfAndMarkdownStayIsolatedWithoutOcr() throws Exception {
        when(ocrGateway.available()).thenReturn(false);
        writeEmptyPdf(corpusDir.resolve("scan.pdf"), 1);
        Files.writeString(corpusDir.resolve("note.md"), "# 标题\n\n正文");
        CorpusDocumentRecord pdf = insertParsing("scan.pdf");
        CorpusDocumentRecord md = insertParsing("note.md");
        CorpusDocumentParseService parseService = service();

        parseService.executeParse(corpusKey, corpusDir, pdf.getId(), false);
        parseService.executeParse(corpusKey, corpusDir, md.getId(), false);

        CorpusDocumentRecord pdfAfter = ledger.findById(pdf.getId()).orElseThrow();
        CorpusDocumentRecord mdAfter = ledger.findById(md.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_PARSING.name(), pdfAfter.getStatus());
        assertTrue(pdfAfter.getErrorMessage().contains(OcrGatewayConstants.UNCONFIGURED_MESSAGE));
        assertEquals(CorpusDocumentStatus.PARSED.name(), mdAfter.getStatus());
    }

    @Test
    void scannedPdfUsesOcrWhenBound() throws Exception {
        when(ocrGateway.available()).thenReturn(true);
        when(ocrGateway.recognize(any())).thenReturn("扫描正文");
        writeEmptyPdf(corpusDir.resolve("scan.pdf"), 1);
        CorpusDocumentRecord row = insertParsing("scan.pdf");

        service().executeParse(corpusKey, corpusDir, row.getId(), false);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), after.getStatus());
        assertTrue(Files.readString(corpusDir.resolve(after.getParsedPath())).contains("扫描正文"));
    }

    @Test
    void imageWithoutOcrFailsAndWithOcrParses() throws Exception {
        Files.write(corpusDir.resolve("shot.png"), OcrUpstreamSupport.tinyPngBytes());
        when(ocrGateway.available()).thenReturn(false);
        CorpusDocumentRecord missing = insertParsing("shot.png");
        service().executeParse(corpusKey, corpusDir, missing.getId(), false);
        CorpusDocumentRecord failed = ledger.findById(missing.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_PARSING.name(), failed.getStatus());
        assertTrue(failed.getErrorMessage().contains(OcrGatewayConstants.UNCONFIGURED_MESSAGE));

        Files.write(corpusDir.resolve("ok.png"), OcrUpstreamSupport.tinyPngBytes());
        when(ocrGateway.available()).thenReturn(true);
        when(ocrGateway.recognize(any())).thenReturn("图片文字");
        CorpusDocumentRecord ok = insertParsing("ok.png");
        service().executeParse(corpusKey, corpusDir, ok.getId(), false);
        CorpusDocumentRecord parsed = ledger.findById(ok.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.PARSED.name(), parsed.getStatus());
        assertTrue(Files.readString(corpusDir.resolve(parsed.getParsedPath())).contains("图片文字"));
    }

    @Test
    void tooManyPagesFailBeforeOcr() throws Exception {
        when(ocrGateway.available()).thenReturn(true);
        writeEmptyPdf(corpusDir.resolve("long.pdf"), PdfOcrConstants.MAX_PAGES + 1);
        CorpusDocumentRecord row = insertParsing("long.pdf");

        service().executeParse(corpusKey, corpusDir, row.getId(), false);

        CorpusDocumentRecord after = ledger.findById(row.getId()).orElseThrow();
        assertEquals(CorpusDocumentStatus.ERROR_PARSING.name(), after.getStatus());
        assertTrue(after.getErrorMessage().contains("超过 OCR 上限"));
        verify(ocrGateway, never()).recognize(any());
    }

    private CorpusDocumentParseService service() {
        DocumentParserRegistry registry = new DocumentParserRegistry(List.of(
                new MdDocumentParser(),
                new PdfDocumentParser(ocrGateway),
                new ImageDocumentParser(ocrGateway)));
        return new CorpusDocumentParseService(ledger, registry);
    }

    private CorpusDocumentRecord insertParsing(String path) {
        Instant now = Instant.now();
        CorpusDocumentRecord row = new CorpusDocumentRecord();
        row.setCorpusKey(corpusKey.value());
        row.setRelativePath(path);
        row.setFileSize(1L);
        row.setContentHash("h");
        row.setStatus(CorpusDocumentStatus.PARSING.name());
        row.setUploadedAt(now);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        return mapper.selectById(row.getId());
    }

    private static void writeTextPdf(Path path, String text) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            doc.save(path.toFile());
        }
    }

    private static void writeEmptyPdf(Path path, int pages) throws Exception {
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                doc.addPage(new PDPage());
            }
            doc.save(path.toFile());
        }
    }
}
