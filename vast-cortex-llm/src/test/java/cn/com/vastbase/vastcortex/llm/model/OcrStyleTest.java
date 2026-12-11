package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OcrStyleTest {

    @Test
    void parseStrictAcceptsKnownValues() {
        assertEquals(OcrStyle.OPENAI, OcrStyle.parseStrict("openai"));
        assertEquals(OcrStyle.MULTIPART, OcrStyle.parseStrict("multipart"));
        assertNull(OcrStyle.parseStrict(null));
        assertNull(OcrStyle.parseStrict(" "));
    }

    @Test
    void parseStrictRejectsUnknown() {
        assertThrows(VastCortexBadRequestException.class, () -> OcrStyle.parseStrict("chat"));
    }

    @Test
    void resolveDefaults() {
        ModelConfig cfg = new ModelConfig();
        assertEquals(OcrStyle.OPENAI, cfg.resolveOcrStyle());
        assertEquals("file", cfg.resolveMultipartField());
        cfg.setMultipartField("  image  ");
        assertEquals("image", cfg.resolveMultipartField());
    }
}
