package cn.com.vastbase.vastcortex.llm.gateway.ocr;

import java.time.Duration;

/**
 * 进程内 OCR 调用常量。
 */
public final class OcrGatewayConstants {

    /** 单次识别的读超时。 */
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    /** 未绑定系统别名 {@code ocr} 时的失败原因，解析台账原样保留。 */
    public static final String UNCONFIGURED_MESSAGE = "未配置系统 OCR";

    /** openai 风格识别的 max_tokens，避免长页被截断。 */
    public static final int OPENAI_MAX_TOKENS = 4096;

    /** 识别提示，只要图中文字。 */
    public static final String RECOGNIZE_PROMPT = "请只输出图片中的文字。";

    private OcrGatewayConstants() {
    }
}
