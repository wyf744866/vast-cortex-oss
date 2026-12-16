package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGateway;
import cn.com.vastbase.vastcortex.llm.gateway.ocr.OcrGatewayConstants;
import cn.com.vastbase.vastcortex.rag.corpus.store.CorpusFileRef;
import org.springframework.ai.document.Document;

import java.util.Map;

/** PDF / 图片解析共用的 OCR 前置检查与文档元数据。 */
final class OcrParseSupport {

    private OcrParseSupport() {
    }

    static void requireAvailable(OcrGateway ocrGateway) {
        if (ocrGateway == null || !ocrGateway.available()) {
            throw new VastCortexLLMUnavailableException(OcrGatewayConstants.UNCONFIGURED_MESSAGE);
        }
    }

    static Document document(CorpusFileRef file, String text) {
        return new Document(text, Map.of(
                "file", file.fileName(),
                "relative_path", file.relativePath()));
    }
}