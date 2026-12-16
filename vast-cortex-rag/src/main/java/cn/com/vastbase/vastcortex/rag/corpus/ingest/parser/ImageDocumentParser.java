package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

/**
 * 图片直接走系统 OCR。未配置 OCR 时失败，不在导入阶段拦截。
 */
@Component
public class ImageDocumentParser implements DocumentParser {

    private final OcrGateway ocrGateway;

    public ImageDocumentParser(OcrGateway ocrGateway) {
        this.ocrGateway = ocrGateway;
    }

    @Override
    public List<String> extensions() {
        return List.of("jpg", "jpeg", "png", "webp");
    }

    @Override
    public List<Document> parse(CorpusFileRef file) throws IOException {
        OcrParseSupport.requireAvailable(ocrGateway);
        String text = ocrGateway.recognize(Files.readAllBytes(file.absolutePath()));
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return List.of(OcrParseSupport.document(file, text.trim()));
    }
}
