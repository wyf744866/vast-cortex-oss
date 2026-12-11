package cn.com.vastbase.vastcortex.rag.remote.model;

/**
 * 远程知识库下的可检索单元（RAGFlow 称 dataset，其它产品可能叫 collection）。
 */
public class RemoteDataset {

    private String id;
    private String name;
    private String description;
    private Integer documentCount;
    private Integer chunkCount;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getDocumentCount() {
        return documentCount;
    }

    public void setDocumentCount(Integer documentCount) {
        this.documentCount = documentCount;
    }

    public Integer getChunkCount() {
        return chunkCount;
    }

    public void setChunkCount(Integer chunkCount) {
        this.chunkCount = chunkCount;
    }
}
