package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * GENERIC_TOKEN 路径下的简易 PDF 解析：整文件提取文本为单个源文档。
 */
@Component
public class PdfDocumentParser implements DocumentParser {

    @Override
    public String extension() {
        return "pdf";
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        try (PDDocument document = Loader.loadPDF(file.absolutePath().toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            String text = stripper.getText(document);
            if (text == null || text.isBlank()) {
                return List.of();
            }
            return List.of(new Document(text.trim(), Map.of(
                    "file", file.fileName(),
                    "relative_path", file.relativePath())));
        }
    }
}
