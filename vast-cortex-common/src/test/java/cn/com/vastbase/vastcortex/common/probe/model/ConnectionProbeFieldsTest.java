package cn.com.vastbase.vastcortex.common.probe.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConnectionProbeFieldsTest {

    @Test
    void selectColsPrefixedAddsAlias() {
        assertThat(ConnectionProbeFields.selectColsPrefixed("e"))
                .isEqualTo("e.probe_status, e.probe_summary, e.probe_message, "
                        + "e.probe_failures, e.last_probe_at, e.last_ok_at");
    }

    @Test
    void selectColsPrefixedBlankFallsBack() {
        assertThat(ConnectionProbeFields.selectColsPrefixed(" "))
                .isEqualTo(ConnectionProbeFields.SELECT_COLS);
        assertThat(ConnectionProbeFields.selectColsPrefixed(null))
                .isEqualTo(ConnectionProbeFields.SELECT_COLS);
    }
}
