package cn.com.vastbase.vastcortex.rag.remote.model;

/**
 * 统一检索命中。{@code score} 仅在同一连接内可比。
 */
public class RemoteHit {

    private String content;
    private String documentName;
    private String datasetId;
    private Double score;

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getDocumentName() {
        return documentName;
    }

    public void setDocumentName(String documentName) {
        this.documentName = documentName;
    }

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
    }

    public Double getScore() {
        return score;
    }

    public void setScore(Double score) {
        this.score = score;
    }
}
