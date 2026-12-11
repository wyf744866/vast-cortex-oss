package cn.com.vastbase.vastcortex.common.probe.http;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeHttpTest {

    @Test
    void failureStatusOrNullMapsAuthAndUnreachable() {
        assertThat(ProbeHttp.failureStatusOrNull(200)).isNull();
        assertThat(ProbeHttp.failureStatusOrNull(401)).isEqualTo(ProbeStatus.AUTH_FAILED);
        assertThat(ProbeHttp.failureStatusOrNull(403)).isEqualTo(ProbeStatus.AUTH_FAILED);
        assertThat(ProbeHttp.failureStatusOrNull(500)).isEqualTo(ProbeStatus.UNREACHABLE);
    }

    @Test
    void stringFieldSkipsBlank() {
        assertThat(ProbeHttp.stringField(Map.of("id", "a"), "id")).isEqualTo("a");
        assertThat(ProbeHttp.stringField(Map.of("id", "  "), "id")).isNull();
        assertThat(ProbeHttp.stringField(Map.of(), "id")).isNull();
    }

    @Test
    void isTransientIoRecognizesStaleKeepAlive() {
        assertThat(ProbeHttp.isTransientIo(
                new IOException("HTTP/1.1 header parser received no bytes"))).isTrue();
        assertThat(ProbeHttp.isTransientIo(new IOException("Connection reset"))).isTrue();
        assertThat(ProbeHttp.isTransientIo(new IOException("broken pipe"))).isTrue();
        assertThat(ProbeHttp.isTransientIo(new IOException("unparseable response"))).isFalse();
        assertThat(ProbeHttp.isTransientIo(null)).isFalse();
    }
}
