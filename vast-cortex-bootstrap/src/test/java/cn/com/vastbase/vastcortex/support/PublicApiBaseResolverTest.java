package cn.com.vastbase.vastcortex.support;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PublicApiBaseResolverTest {

    @Test
    void usesConfiguredServerPortNotRequestPort() {
        PublicApiBaseResolver resolver = new PublicApiBaseResolver(19000);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/admin/api-keys/1");
        request.setScheme("http");
        request.setServerName("127.0.0.1");
        request.setServerPort(5173);

        assertEquals("http://127.0.0.1:19000/api/v1", resolver.resolve(request));
    }

    @Test
    void omitsDefaultHttpsPort() {
        assertEquals("https://api.example.com/api/v1",
                PublicApiBaseResolver.formatBase("https", "api.example.com", 443));
    }
}
