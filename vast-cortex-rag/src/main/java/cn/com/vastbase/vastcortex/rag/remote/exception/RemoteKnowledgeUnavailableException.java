package cn.com.vastbase.vastcortex.rag.remote.exception;

import cn.com.vastbase.vastcortex.common.exception.VastCortexErrorCode;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;

/**
 * 进程内远程知识检索 / 列数据集失败。按 {@link Reason} 映射 HTTP 状态。
 */
public class RemoteKnowledgeUnavailableException extends VastCortexException {

    public enum Reason {
        /** 连接 id 不存在 */
        NOT_FOUND,
        /** 连接已禁用，不可列数据集 / 检索 */
        DISABLED,
        /** 库内 type 无对应适配器（脏数据） */
        UNSUPPORTED_TYPE,
        /** 上游不可达、鉴权失败或响应无法解析 */
        UPSTREAM_ERROR
    }

    private final Reason reason;

    public RemoteKnowledgeUnavailableException(Reason reason, String message) {
        super(errorCodeFor(reason), message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }

    public static RemoteKnowledgeUnavailableException notFound() {
        return new RemoteKnowledgeUnavailableException(Reason.NOT_FOUND, "remote knowledge connection not found");
    }

    public static RemoteKnowledgeUnavailableException disabled() {
        return new RemoteKnowledgeUnavailableException(Reason.DISABLED, "remote knowledge connection is disabled");
    }

    public static RemoteKnowledgeUnavailableException unsupportedType(String type) {
        return new RemoteKnowledgeUnavailableException(
                Reason.UNSUPPORTED_TYPE, "unsupported remote knowledge type: " + type);
    }

    public static RemoteKnowledgeUnavailableException upstream(String reason) {
        String safe = reason == null || reason.isBlank() ? "upstream error" : reason;
        return new RemoteKnowledgeUnavailableException(Reason.UPSTREAM_ERROR, safe);
    }

    private static VastCortexErrorCode errorCodeFor(Reason reason) {
        if (reason == Reason.NOT_FOUND) {
            return VastCortexErrorCode.NOT_FOUND;
        }
        if (reason == Reason.UPSTREAM_ERROR) {
            return VastCortexErrorCode.REMOTE_KNOWLEDGE_UPSTREAM;
        }
        return VastCortexErrorCode.BAD_REQUEST;
    }
}
