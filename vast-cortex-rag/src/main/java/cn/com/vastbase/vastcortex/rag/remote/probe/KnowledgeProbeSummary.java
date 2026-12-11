package cn.com.vastbase.vastcortex.rag.remote.probe;

import java.util.ArrayList;
import java.util.List;

/**
 * RAGFlow 数据集摘要。
 */
public class KnowledgeProbeSummary {

    private int total;
    private List<DatasetItem> datasets = new ArrayList<>();

    public int getTotal() {
        return total;
    }

    public void setTotal(int total) {
        this.total = total;
    }

    public List<DatasetItem> getDatasets() {
        return datasets;
    }

    public void setDatasets(List<DatasetItem> datasets) {
        if (datasets == null) {
            this.datasets = new ArrayList<>();
            return;
        }
        this.datasets = datasets;
    }

    public static class DatasetItem {
        private String id;
        private String name;
        /** 文档数（RAGFlow document_count） */
        private Integer documentCount;
        /** 切片数（RAGFlow chunk_count） */
        private Integer chunkCount;
        private String description;
        private String embeddingModel;

        public DatasetItem() {
        }

        public DatasetItem(String id, String name) {
            this.id = id;
            this.name = name;
        }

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

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getEmbeddingModel() {
            return embeddingModel;
        }

        public void setEmbeddingModel(String embeddingModel) {
            this.embeddingModel = embeddingModel;
        }
    }
}
