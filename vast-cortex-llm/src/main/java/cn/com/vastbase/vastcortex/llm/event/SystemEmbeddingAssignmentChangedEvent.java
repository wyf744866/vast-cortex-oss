package cn.com.vastbase.vastcortex.llm.event;

/**
 * 系统 Embedding 指定发生变化（换绑、清空）。RAG 侧应把内置语料标为待重建。
 */
public final class SystemEmbeddingAssignmentChangedEvent {

    private final String previousModelId;
    private final String currentModelId;

    public SystemEmbeddingAssignmentChangedEvent(String previousModelId, String currentModelId) {
        this.previousModelId = previousModelId;
        this.currentModelId = currentModelId;
    }

    public String getPreviousModelId() {
        return previousModelId;
    }

    public String getCurrentModelId() {
        return currentModelId;
    }
}
