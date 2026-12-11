package cn.com.vastbase.vastcortex.common.typehandler;

import org.junit.jupiter.api.Test;

import java.sql.ResultSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JsonbStringMapTypeHandlerTest {

    private final JsonbStringMapTypeHandler handler = new JsonbStringMapTypeHandler();

    @Test
    void parseDropsNullValues() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("headers")).thenReturn("{\"User-ID\":\"xxx\",\"X-Foo\":null}");
        Map<String, String> out = handler.getNullableResult(rs, "headers");
        assertEquals(Map.of("User-ID", "xxx"), out);
    }

    @Test
    void parseAllNullValuesBecomesNull() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("headers")).thenReturn("{\"X-Foo\":null}");
        assertNull(handler.getNullableResult(rs, "headers"));
    }
}
