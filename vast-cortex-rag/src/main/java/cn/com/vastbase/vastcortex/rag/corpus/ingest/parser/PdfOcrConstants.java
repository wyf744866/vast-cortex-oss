package cn.com.vastbase.vastcortex.rag.corpus.ingest.parser;

/**
 * 扫描 PDF 走系统 OCR 时的阈值。有足够文本层时不渲染、不调用 OCR。
 */
public final class PdfOcrConstants {

    /** 文本层短于该字符数视为几乎空，改走 OCR。 */
    public static final int MIN_TEXT_CHARS = 20;

    /** 单次解析最多渲染的页数，超出记失败原因。 */
    public static final int MAX_PAGES = 20;

    /** 渲页 DPI。 */
    public static final float RENDER_DPI = 144f;

    private PdfOcrConstants() {
    }
}
