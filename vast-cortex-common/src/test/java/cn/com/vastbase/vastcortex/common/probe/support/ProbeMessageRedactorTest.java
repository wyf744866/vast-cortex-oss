package cn.com.vastbase.vastcortex.common.probe.support;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeMessageRedactorTest {

    @Test
    void redactsBearerToken() {
        String out = ProbeMessageRedactor.redact("Authorization Bearer sk-abc123xyz failed");
        assertThat(out).doesNotContain("sk-abc123xyz");
        assertThat(out).contains("Bearer ***");
    }

    @Test
    void redactsBasicToken() {
        String out = ProbeMessageRedactor.redact("got Basic dXNlcjpwYXNz response");
        assertThat(out).doesNotContain("dXNlcjpwYXNz");
        assertThat(out).contains("Basic ***");
    }

    @Test
    void redactsBasicBase64UrlToken() {
        String out = ProbeMessageRedactor.redact("Basic abc-_DEF012+/== trailing");
        assertThat(out).doesNotContain("abc-_DEF012+/==");
        assertThat(out).contains("Basic ***");
    }

    @Test
    void redactsVendorKeyPrefixes() {
        String out = ProbeMessageRedactor.redact(
                "keys sk-abc12345xyz rk-deadbeef01 gsk-helloWorld1 api-tokenvalue99");
        assertThat(out).doesNotContain("sk-abc12345xyz");
        assertThat(out).doesNotContain("rk-deadbeef01");
        assertThat(out).doesNotContain("gsk-helloWorld1");
        assertThat(out).doesNotContain("api-tokenvalue99");
        assertThat(out).contains("***");
    }

    @Test
    void redactsQuerySecrets() {
        String out = ProbeMessageRedactor.redact("url?api_key=secret123&x=1");
        assertThat(out).doesNotContain("secret123");
        assertThat(out).contains("api_key=***");
    }

    @Test
    void returnsNullForBlank() {
        assertThat(ProbeMessageRedactor.redact(null)).isNull();
        assertThat(ProbeMessageRedactor.redact("   ")).isNull();
    }
}
