package cn.com.vastbase.vastcortex.common.probe.model;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * 连接行上的探活字段载体，供各资源 entity / repository 复用。
 */
public class ConnectionProbeFields {

    private ProbeStatus probeStatus = ProbeStatus.UNPROBED;
    private String probeSummary;
    private String probeMessage;
    private int probeFailures;
    private Instant lastProbeAt;
    private Instant lastOkAt;

    public ProbeStatus getProbeStatus() {
        return probeStatus;
    }

    public void setProbeStatus(ProbeStatus probeStatus) {
        this.probeStatus = probeStatus == null ? ProbeStatus.UNPROBED : probeStatus;
    }

    public String getProbeSummary() {
        return probeSummary;
    }

    public void setProbeSummary(String probeSummary) {
        this.probeSummary = probeSummary;
    }

    public String getProbeMessage() {
        return probeMessage;
    }

    public void setProbeMessage(String probeMessage) {
        this.probeMessage = probeMessage;
    }

    public int getProbeFailures() {
        return probeFailures;
    }

    public void setProbeFailures(int probeFailures) {
        this.probeFailures = Math.max(0, probeFailures);
    }

    public Instant getLastProbeAt() {
        return lastProbeAt;
    }

    public void setLastProbeAt(Instant lastProbeAt) {
        this.lastProbeAt = lastProbeAt;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }

    public void setLastOkAt(Instant lastOkAt) {
        this.lastOkAt = lastOkAt;
    }

    public void apply(ProbeWriteDecision decision) {
        this.probeStatus = decision.getStatus();
        this.probeFailures = decision.getFailures();
        this.probeMessage = decision.getMessage();
        this.probeSummary = decision.getSummaryJson();
        this.lastProbeAt = decision.getLastProbeAt();
        if (decision.getLastOkAt() != null) {
            this.lastOkAt = decision.getLastOkAt();
        }
    }

    private static final String[] PROBE_COLUMN_NAMES = {
            "probe_status",
            "probe_summary",
            "probe_message",
            "probe_failures",
            "last_probe_at",
            "last_ok_at"
    };

    public static final String SELECT_COLS = String.join(", ", PROBE_COLUMN_NAMES);

    /**
     * 带表别名前缀的探活列清单，避免各 Repository 手抄一份。
     */
    public static String selectColsPrefixed(String tableAlias) {
        if (tableAlias == null || tableAlias.isBlank()) {
            return SELECT_COLS;
        }
        String prefix = tableAlias.trim() + ".";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < PROBE_COLUMN_NAMES.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(prefix).append(PROBE_COLUMN_NAMES[i]);
        }
        return sb.toString();
    }

    public static void mapInto(ResultSet rs, ConnectionProbeFields target) throws SQLException {
        target.setProbeStatus(ProbeStatus.fromString(rs.getString("probe_status")));
        target.setProbeSummary(rs.getString("probe_summary"));
        target.setProbeMessage(rs.getString("probe_message"));
        target.setProbeFailures(rs.getInt("probe_failures"));
        Timestamp lastProbe = rs.getTimestamp("last_probe_at");
        if (lastProbe != null) {
            target.setLastProbeAt(lastProbe.toInstant());
        }
        Timestamp lastOk = rs.getTimestamp("last_ok_at");
        if (lastOk != null) {
            target.setLastOkAt(lastOk.toInstant());
        }
    }

    public static Timestamp toTimestamp(Instant instant) {
        if (instant == null) {
            return null;
        }
        return Timestamp.from(instant);
    }
}
