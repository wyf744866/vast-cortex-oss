package cn.com.vastbase.vastcortex.rag.remote.model;

import java.util.Locale;

/**
 * 远程知识连接类型；取值与库表 {@code type}、适配器 {@code type()}、管理面 JSON 一致。
 */
public enum RemoteKnowledgeType {

    /** RAGFlow 知识库服务。 */
    RAGFLOW("ragflow");

    private final String value;

    RemoteKnowledgeType(String value) {
        this.value = value;
    }

    /** 持久化 / API / 适配器注册用的规范字符串。 */
    public String getValue() {
        return value;
    }

    /**
     * 解析类型字符串；空白或不识别时返回 {@code null}。
     */
    public static RemoteKnowledgeType fromValue(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (RemoteKnowledgeType type : values()) {
            if (type.value.equals(normalized)) {
                return type;
            }
        }
        return null;
    }
}
