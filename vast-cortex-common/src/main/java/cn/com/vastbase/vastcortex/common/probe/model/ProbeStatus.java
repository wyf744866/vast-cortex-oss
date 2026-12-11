package cn.com.vastbase.vastcortex.common.probe.model;

/**
 * 远程连接探活连通状态。取值与管理面展示、runtime 下发判定共用。
 */
public enum ProbeStatus {

    /** 从未探过 */
    UNPROBED,
    /** 探针通过 */
    OK,
    /** 401 / 403 */
    AUTH_FAILED,
    /** DNS / 连接拒绝 / 超时 / TLS 失败 */
    UNREACHABLE,
    /** HTTP 成功但业务码或 body 无法按约定解析 */
    BAD_RESPONSE,
    /** 协议方言或握手无法完成（MCP 等） */
    UNVERIFIED;

    /**
     * 知识 / 评测是否仍可进入 runtime 下发。
     * {@code null} 与 {@link #UNPROBED} 同等放行（存量行或迁移默认）。
     */
    public static boolean isDeliverable(ProbeStatus status) {
        if (status == null) {
            return true;
        }
        return status == UNPROBED || status == OK;
    }

    public static ProbeStatus fromString(String value) {
        if (value == null || value.isBlank()) {
            return UNPROBED;
        }
        try {
            return ProbeStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return UNPROBED;
        }
    }
}
