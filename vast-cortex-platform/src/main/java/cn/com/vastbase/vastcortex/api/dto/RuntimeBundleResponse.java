package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime 配置包响应（按 API Key 项目过滤后下发）。
 */
@Schema(description = "Runtime Bundle：模型网关、推理端点、远程知识 / MCP / 评测连接等")
public class RuntimeBundleResponse {

    @Schema(description = "配置修订号；客户端据此判断是否需要刷新")
    private long revision;

    @Schema(description = "模型网关入口")
    private ModelGatewayView modelGateway;

    @Schema(description = "对本项目可见的对话模型 ID 列表")
    private List<String> models = new ArrayList<>();

    @Schema(description = "推理专用端点（embedding / rerank / ocr）")
    private InferenceEndpoints inference;

    @Schema(description = "对本项目可见的远程知识连接（仅探活 OK 的启用项）")
    private List<RemoteKnowledgeResponse> knowledge = new ArrayList<>();

    @Schema(description = "对本项目可见的远程 MCP 端点")
    private List<RemoteMcpResponse> mcpServers = new ArrayList<>();

    @Schema(description = "对本项目可见的评测连接（仅探活 OK 的启用项）")
    private List<EvaluationResponse> evaluation = new ArrayList<>();

    public long getRevision() {
        return revision;
    }

    public void setRevision(long revision) {
        this.revision = revision;
    }

    public ModelGatewayView getModelGateway() {
        return modelGateway;
    }

    public void setModelGateway(ModelGatewayView modelGateway) {
        this.modelGateway = modelGateway;
    }

    public List<String> getModels() {
        return models;
    }

    public void setModels(List<String> models) {
        this.models = models;
    }

    public InferenceEndpoints getInference() {
        return inference;
    }

    public void setInference(InferenceEndpoints inference) {
        this.inference = inference;
    }

    public List<RemoteKnowledgeResponse> getKnowledge() {
        return knowledge;
    }

    public void setKnowledge(List<RemoteKnowledgeResponse> knowledge) {
        this.knowledge = knowledge;
    }

    public List<RemoteMcpResponse> getMcpServers() {
        return mcpServers;
    }

    public void setMcpServers(List<RemoteMcpResponse> mcpServers) {
        this.mcpServers = mcpServers;
    }

    public List<EvaluationResponse> getEvaluation() {
        return evaluation;
    }

    public void setEvaluation(List<EvaluationResponse> evaluation) {
        this.evaluation = evaluation;
    }

    /**
     * 模型网关视图。
     */
    @Schema(description = "模型网关入口地址")
    public static class ModelGatewayView {

        @Schema(description = "网关 Base URL")
        private String baseUrl;

        public static ModelGatewayView of(String baseUrl) {
            ModelGatewayView view = new ModelGatewayView();
            view.baseUrl = baseUrl;
            return view;
        }

        public String getBaseUrl() {
            return baseUrl;
        }
    }

    /**
     * 推理端点集合。
     */
    @Schema(description = "embedding / rerank / ocr 推理端点")
    public static class InferenceEndpoints {

        @Schema(description = "Embedding 端点")
        private InferenceEndpoint embedding;

        @Schema(description = "Rerank 端点")
        private InferenceEndpoint rerank;

        @Schema(description = "OCR 端点")
        private InferenceEndpoint ocr;

        public InferenceEndpoint getEmbedding() {
            return embedding;
        }

        public void setEmbedding(InferenceEndpoint embedding) {
            this.embedding = embedding;
        }

        public InferenceEndpoint getRerank() {
            return rerank;
        }

        public void setRerank(InferenceEndpoint rerank) {
            this.rerank = rerank;
        }

        public InferenceEndpoint getOcr() {
            return ocr;
        }

        public void setOcr(InferenceEndpoint ocr) {
            this.ocr = ocr;
        }
    }

    /**
     * 单个推理端点。
     */
    @Schema(description = "推理端点连接信息")
    public static class InferenceEndpoint {

        @Schema(description = "模型标识")
        private String model;

        @Schema(description = "服务 Base URL（供应商根地址；兼容旧客户端）")
        private String baseUrl;

        @Schema(description = "最终可 POST 的绝对地址（按 pathStyle / ocrStyle 解析；有 url 时勿再拼标准 path）")
        private String url;

        @Schema(description = "API Key（明文下发，供 runtime 调用）")
        private String apiKey;

        @Schema(description = "OCR 调用方式：openai / multipart（仅 ocr）")
        private String ocrStyle;

        @Schema(description = "multipart 表单字段名（仅 ocr multipart）")
        private String multipartField;

        public static InferenceEndpoint of(String model, String baseUrl, String apiKey) {
            return of(model, baseUrl, null, apiKey);
        }

        public static InferenceEndpoint of(String model, String baseUrl, String url, String apiKey) {
            InferenceEndpoint row = new InferenceEndpoint();
            row.model = model;
            row.baseUrl = baseUrl;
            row.url = url;
            row.apiKey = apiKey;
            return row;
        }

        public String getModel() {
            return model;
        }

        public String getBaseUrl() {
            return baseUrl;
        }

        public String getUrl() {
            return url;
        }

        public String getApiKey() {
            return apiKey;
        }

        public String getOcrStyle() {
            return ocrStyle;
        }

        public void setOcrStyle(String ocrStyle) {
            this.ocrStyle = ocrStyle;
        }

        public String getMultipartField() {
            return multipartField;
        }

        public void setMultipartField(String multipartField) {
            this.multipartField = multipartField;
        }
    }
}
