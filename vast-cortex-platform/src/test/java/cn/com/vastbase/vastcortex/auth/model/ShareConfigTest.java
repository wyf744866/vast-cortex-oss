package cn.com.vastbase.vastcortex.auth.model;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareConfigTest {

    private static final String DEFAULT_JSON =
            "{\"version\":2,\"read_scope\":{\"access_level\":\"global\",\"department_ids\":[],\"user_ids\":[]}}";

    @Test
    void defaultGlobalRoundTrip() {
        ShareConfig config = ShareConfig.defaultGlobal();
        config.validateForWrite();
        String json = config.toJson();
        assertTrue(json.contains("\"access_level\":\"global\""));
        assertTrue(json.contains("\"read_scope\""));

        ShareConfig parsed = ShareConfig.parseJson(json);
        assertEquals(ShareConfig.VERSION, parsed.getVersion());
        assertEquals(ShareConfig.ACCESS_GLOBAL, parsed.getReadScope().getAccessLevel());
        parsed.validateForWrite();
    }

    @Test
    void parseSeedJson() {
        ShareConfig parsed = ShareConfig.parseJson(DEFAULT_JSON);
        assertEquals(ShareConfig.ACCESS_GLOBAL, parsed.getReadScope().getAccessLevel());
        parsed.validateForWrite();
    }

    @Test
    void rejectUserAccessLevelOnWrite() {
        ShareConfig config = ShareConfig.defaultGlobal();
        config.getReadScope().setAccessLevel(ShareConfig.ACCESS_USER);
        assertThrows(VastCortexBadRequestException.class, config::validateForWrite);
    }

    @Test
    void rejectDepartmentAccessLevelOnWrite() {
        ShareConfig config = ShareConfig.defaultGlobal();
        config.getReadScope().setAccessLevel(ShareConfig.ACCESS_DEPARTMENT);
        assertThrows(VastCortexBadRequestException.class, config::validateForWrite);
    }
}
