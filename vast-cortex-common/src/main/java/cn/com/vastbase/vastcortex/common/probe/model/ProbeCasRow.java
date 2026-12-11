package cn.com.vastbase.vastcortex.common.probe.model;

import java.time.Instant;

/**
 * 参与探活 CAS 写库的行视图：配置变更时间 + 探活字段。
 */
public interface ProbeCasRow {

    Instant getUpdatedAt();

    ConnectionProbeFields getProbe();
}
