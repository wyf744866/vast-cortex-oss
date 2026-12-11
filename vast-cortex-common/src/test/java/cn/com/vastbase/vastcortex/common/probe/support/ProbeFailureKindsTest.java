package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.http.HttpTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeFailureKindsTest {

    @Test
    void ioExceptionIsUnreachable() {
        assertThat(ProbeFailureKinds.statusForUnexpected(new IOException("x")))
                .isEqualTo(ProbeStatus.UNREACHABLE);
        assertThat(ProbeFailureKinds.statusForUnexpected(new HttpTimeoutException("t")))
                .isEqualTo(ProbeStatus.UNREACHABLE);
    }

    @Test
    void nestedIoIsUnreachable() {
        RuntimeException wrapped = new RuntimeException("wrap", new IOException("root"));
        assertThat(ProbeFailureKinds.statusForUnexpected(wrapped))
                .isEqualTo(ProbeStatus.UNREACHABLE);
    }

    @Test
    void npeIsBadResponse() {
        assertThat(ProbeFailureKinds.statusForUnexpected(new NullPointerException("bug")))
                .isEqualTo(ProbeStatus.BAD_RESPONSE);
    }
}
