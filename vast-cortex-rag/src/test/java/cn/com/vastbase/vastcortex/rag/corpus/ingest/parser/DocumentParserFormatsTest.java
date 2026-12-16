package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStore;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileStoreConstants;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.document.Document;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class DocumentParserFormatsTest {

    @TempDir
    Path tempDir;

    @Test
    void registryCoversGenericTokenWhitelist() {
        OcrGateway ocrGateway = mock(OcrGateway.class);
        DocumentParserRegistry registry = new DocumentParserRegistry(List.of(
                new MdDocumentParser(),
                new TxtDocumentParser(),
                new PdfDocumentParser(ocrGateway),
                new HtmlDocumentParser(),
                new CsvDocumentParser(),
                new DocxDocumentParser(),
                new ImageDocumentParser(ocrGateway)));
        Set<String> fromRegistry = new HashSet<>(registry.supportedExtensions());
        assertEquals(CorpusFileStoreConstants.GENERIC_TOKEN_EXTENSIONS, fromRegistry);
        assertTrue(CorpusFileStore.isAllowedExtension("png", ChunkPolicyType.GENERIC_TOKEN));
        assertTrue(CorpusFileStore.isAllowedExtension("webp", ChunkPolicyType.GENERIC_TOKEN));
    }

    @Test
    void markdownAliasUsesMdParser() throws Exception {
        Path file = tempDir.resolve("note.markdown");
        Files.writeString(file, "# Title\n\nhello");
        List<Document> docs = new MdDocumentParser().parse(ref("note.markdown", file));
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getText().contains("hello"));
    }

    @Test
    void htmlParserStripsTags() throws Exception {
        Path file = tempDir.resolve("page.html");
        Files.writeString(file, "<html><body><h1>Hi</h1><p>world</p><script>x()</script></body></html>");
        List<Document> docs = new HtmlDocumentParser().parse(ref("page.html", file));
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getText().contains("Hi"));
        assertTrue(docs.get(0).getText().contains("world"));
        assertFalse(docs.get(0).getText().contains("x()"));
    }

    @Test
    void csvParserReadsRawText() throws Exception {
        Path file = tempDir.resolve("data.csv");
        Files.writeString(file, "a,b\n1,2\n", StandardCharsets.UTF_8);
        List<Document> docs = new CsvDocumentParser().parse(ref("data.csv", file));
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getText().contains("a,b"));
    }

    @Test
    void docxParserExtractsParagraphs() throws Exception {
        Path file = tempDir.resolve("memo.docx");
        try (XWPFDocument doc = new XWPFDocument()) {
            XWPFParagraph p = doc.createParagraph();
            XWPFRun run = p.createRun();
            run.setText("docx body line");
            try (var out = Files.newOutputStream(file)) {
                doc.write(out);
            }
        }
        List<Document> docs = new DocxDocumentParser().parse(ref("memo.docx", file));
        assertEquals(1, docs.size());
        assertTrue(docs.get(0).getText().contains("docx body line"));
    }

    private static CorpusFileRef ref(String relative, Path absolute) {
        return new CorpusFileRef(relative, absolute);
    }
}
