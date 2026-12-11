package cn.com.vastbase.vastcortex.agent.access.session;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PublicStoreSessionKeyCodecTest {

    private final PublicStoreSessionKeyCodec codec = new PublicStoreSessionKeyCodec();

    @Test
    void roundTripClientAndStoreIds() {
        String store = codec.toStoreSessionId("key-ak-1", "thread-1");
        assertEquals("key-ak-1__thread-1", store);
        assertEquals("thread-1", codec.toClientSessionId("key-ak-1", store));
    }

    @Test
    void rejectsClientIdWithSeparator() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> codec.toStoreSessionId("key-ak-1", "a__b"));
    }

    @Test
    void rejectsStoreIdFromOtherTenant() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> codec.toClientSessionId("key-ak-1", "key-other__thread-1"));
    }
}
