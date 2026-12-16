package cn.com.vastbase.vastcortex.llm.gateway.ocr;

/**
 * 进程内 OCR 网关。走系统别名 {@code ocr}，与 {@code EmbeddingGateway} 对称。
 * OCR 没有 ModelRuntime，调用方只拿识别文本。
 */
public interface OcrGateway {

    /** 系统别名 {@code ocr} 已指定、启用且类型为 OCR。 */
    boolean available();

    /**
     * 识别图片字节。未配置时抛出的消息含「未配置系统 OCR」。
     *
     * @param imageBytes 图片原文，非空
     * @return 识别文本，可为空串
     */
    String recognize(byte[] imageBytes);
}
