package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * GENERIC_TOKEN 路径下的 PDF 解析：先取文本层；几乎为空时渲页并调用系统 OCR。
 */
@Component
public class PdfDocumentParser implements DocumentParser {

    private final OcrGateway ocrGateway;

    public PdfDocumentParser(OcrGateway ocrGateway) {
        this.ocrGateway = ocrGateway;
    }

    @Override
    public List<String> extensions() {
        return List.of("pdf");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(file.absolutePath().toFile())) {
            String text = new PDFTextStripper().getText(pdf);
            String normalized = text == null ? "" : text.trim();
            if (normalized.codePointCount(0, normalized.length()) >= PdfOcrConstants.MIN_TEXT_CHARS) {
                return List.of(OcrParseSupport.document(file, normalized));
            }
            String recognized = recognizePages(pdf);
            if (recognized.isBlank()) {
                return List.of();
            }
            return List.of(OcrParseSupport.document(file, recognized.trim()));
        }
    }

    private String recognizePages(PDDocument pdf) throws IOException {
        OcrParseSupport.requireAvailable(ocrGateway);
        int pages = pdf.getNumberOfPages();
        if (pages > PdfOcrConstants.MAX_PAGES) {
            throw new VastCortexBadRequestException(
                    "PDF 页数 " + pages + " 超过 OCR 上限 " + PdfOcrConstants.MAX_PAGES);
        }
        PDFRenderer renderer = new PDFRenderer(pdf);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < pages; i++) {
            BufferedImage image = renderer.renderImageWithDPI(i, PdfOcrConstants.RENDER_DPI, ImageType.RGB);
            String pageText = ocrGateway.recognize(toPng(image));
            if (pageText == null || pageText.isBlank()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append("\n\n");
            }
            out.append(pageText.trim());
        }
        return out.toString();
    }

    private static byte[] toPng(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("failed to encode PDF page as png");
        }
        return out.toByteArray();
    }

}
