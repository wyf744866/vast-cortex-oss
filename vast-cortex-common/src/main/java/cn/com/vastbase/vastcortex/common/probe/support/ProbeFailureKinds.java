package cn.com.vastbase.vastcortex.common.probe.support;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import java.io.IOException;

/**
 * 将点测 / 探活中的未预期异常映射为探活状态：网络层 → UNREACHABLE，其余 → BAD_RESPONSE。
 */
public final class ProbeFailureKinds {

    private ProbeFailureKinds() {
    }

    public static ProbeStatus statusForUnexpected(Throwable ex) {
        if (isTransportFailure(ex)) {
            return ProbeStatus.UNREACHABLE;
        }
        return ProbeStatus.BAD_RESPONSE;
    }

    public static boolean isTransportFailure(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof IOException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }
}
