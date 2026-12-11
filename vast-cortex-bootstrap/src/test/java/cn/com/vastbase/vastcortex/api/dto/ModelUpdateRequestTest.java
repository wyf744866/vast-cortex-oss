package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelUpdateRequestTest {

    @Test
    void blankOrMaskedApiKeyKeepsExisting() {
        ModelConfig cfg = existing("sk-real");
        ModelUpdateRequest request = new ModelUpdateRequest();
        request.setApiKey("********");
        request.applyCommonUpdate(cfg);
        assertEquals("sk-real", cfg.getApiKey());

        request.setApiKey("");
        request.applyCommonUpdate(cfg);
        assertEquals("sk-real", cfg.getApiKey());
    }

    @Test
    void newApiKeyOverridesExisting() {
        ModelConfig cfg = existing("sk-real");
        ModelUpdateRequest request = new ModelUpdateRequest();
        request.setApiKey(" sk-new ");
        request.applyCommonUpdate(cfg);
        assertEquals("sk-new", cfg.getApiKey());
    }

    @Test
    void clearOverrideDropsModelKeyEvenIfApiKeyPresent() {
        ModelConfig cfg = existing("sk-real");
        ModelUpdateRequest request = new ModelUpdateRequest();
        request.setApiKey("sk-new");
        request.setClearApiKeyOverride(true);
        request.applyCommonUpdate(cfg);
        assertNull(cfg.getApiKey());
    }

    private static ModelConfig existing(String apiKey) {
        ModelConfig cfg = new ModelConfig();
        cfg.setId("m1");
        cfg.setApiKey(apiKey);
        return cfg;
    }
}
