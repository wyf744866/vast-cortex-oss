package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.EvaluationResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteKnowledgeResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteMcpResponse;
import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.UpstreamEndpoint;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Runtime 配置包装配：按 API Key 项目切片下发知识 / MCP / 评测与推理端点。
 * <p>
 * 知识 / MCP：无项目标注则全项目下发；有标注则仅标注项目；另受探活可下发规则约束。
 */
@Service
public class RuntimeBundleService {

    private static final Logger log = LoggerFactory.getLogger(RuntimeBundleService.class);
    private static final int EVALUATION_EXPECTED_MAX = 1;

    private final RemoteKnowledgeService remoteKnowledgeService;
    private final RemoteMcpService remoteMcpService;
    private final EvaluationService evaluationService;
    private final SystemModelService systemModelService;
    private final ConfigRevisionService configRevisionService;

    public RuntimeBundleService(RemoteKnowledgeService remoteKnowledgeService,
                                RemoteMcpService remoteMcpService,
                                EvaluationService evaluationService,
                                SystemModelService systemModelService,
                                ConfigRevisionService configRevisionService) {
        this.remoteKnowledgeService = remoteKnowledgeService;
        this.remoteMcpService = remoteMcpService;
        this.evaluationService = evaluationService;
        this.systemModelService = systemModelService;
        this.configRevisionService = configRevisionService;
    }

    public boolean unchanged(Long revision) {
        if (revision == null) {
            return false;
        }
        return revision == configRevisionService.current();
    }

    /**
     * @param apiKeyProject   API Key 项目名；空则 evaluation 为空
     * @param gatewayBaseUrl  模型网关 Base URL（由 HTTP 层解析后传入）
     */
    public RuntimeBundleResponse load(String apiKeyProject, String gatewayBaseUrl) {
        RuntimeBundleResponse body = new RuntimeBundleResponse();
        body.setRevision(configRevisionService.current());
        body.setModelGateway(RuntimeBundleResponse.ModelGatewayView.of(gatewayBaseUrl));
        body.setModels(systemModelService.aliases());
        body.setInference(toInference(apiKeyProject));
        body.setKnowledge(toKnowledge(filterDeliverableKnowledge(
                filterByProjectAnnotation(
                        remoteKnowledgeService.listEnabled(),
                        remoteKnowledgeService.listProjectAnnotations(),
                        apiKeyProject,
                        RemoteKnowledgeConnection::getId))));
        body.setMcpServers(toMcp(filterByProjectAnnotation(
                remoteMcpService.listEnabled(),
                remoteMcpService.listProjectAnnotations(),
                apiKeyProject,
                RemoteMcpEndpoint::getId)));
        body.setEvaluation(toEvaluation(filterDeliverableEvaluation(resolveEvaluation(apiKeyProject))));
        return body;
    }

    /**
     * 无标注（map 无键或空列表）→ 全项目可见；有标注 → 仅列表内项目。
     * project 为空时，仅无标注资源可见。
     */
    private static <T> List<T> filterByProjectAnnotation(List<T> rows,
                                                         Map<String, List<String>> annotations,
                                                         String project,
                                                         Function<T, String> idFn) {
        List<T> out = new ArrayList<>();
        for (T row : rows) {
            String id = idFn.apply(row);
            List<String> projects = annotations == null ? null : annotations.get(id);
            if (visibleToProject(projects, project)) {
                out.add(row);
            }
        }
        return out;
    }

    private static boolean visibleToProject(List<String> annotatedProjects, String project) {
        if (annotatedProjects == null || annotatedProjects.isEmpty()) {
            return true;
        }
        if (project == null || project.isBlank()) {
            return false;
        }
        return annotatedProjects.contains(project);
    }

    private static List<RemoteKnowledgeConnection> filterDeliverableKnowledge(
            List<RemoteKnowledgeConnection> rows) {
        List<RemoteKnowledgeConnection> out = new ArrayList<>();
        for (RemoteKnowledgeConnection row : rows) {
            if (ProbeStatus.isDeliverable(row.getProbeStatus())) {
                out.add(row);
            }
        }
        return out;
    }

    private static List<EvaluationConnection> filterDeliverableEvaluation(
            List<EvaluationConnection> rows) {
        List<EvaluationConnection> out = new ArrayList<>();
        for (EvaluationConnection row : rows) {
            if (ProbeStatus.isDeliverable(row.getProbeStatus())) {
                out.add(row);
            }
        }
        return out;
    }

    private List<EvaluationConnection> resolveEvaluation(String project) {
        if (project == null || project.isBlank()) {
            return new ArrayList<>();
        }
        List<EvaluationConnection> rows = evaluationService.listEnabledForProject(project);
        if (rows.size() > EVALUATION_EXPECTED_MAX) {
            log.error(
                    "evaluation binding data corrupt: project={} matched {} enabled rows; returning empty",
                    project,
                    rows.size());
            return new ArrayList<>();
        }
        return rows;
    }

    /** inference 按项目解析：覆盖可用取覆盖连接，无覆盖取系统默认，覆盖失效该段为 null（不回退）。 */
    private RuntimeBundleResponse.InferenceEndpoints toInference(String apiKeyProject) {
        RuntimeBundleResponse.InferenceEndpoints endpoints = new RuntimeBundleResponse.InferenceEndpoints();
        endpoints.setEmbedding(toEndpoint(
                systemModelService.assignedForProject(SystemModelAliases.EMBEDDING, apiKeyProject),
                ModelType.EMBEDDING));
        endpoints.setRerank(toEndpoint(
                systemModelService.assignedForProject(SystemModelAliases.RERANK, apiKeyProject),
                ModelType.RERANK));
        endpoints.setOcr(toEndpoint(
                systemModelService.assignedForProject(SystemModelAliases.OCR, apiKeyProject),
                ModelType.OCR));
        return endpoints;
    }

    private static RuntimeBundleResponse.InferenceEndpoint toEndpoint(
            Optional<ModelConfig> found, ModelType kind) {
        if (found.isEmpty()) {
            return null;
        }
        ModelConfig config = found.get();
        if (!config.isEnabled()) {
            return null;
        }
        String finalUrl = resolveInferenceUrl(config, kind);
        RuntimeBundleResponse.InferenceEndpoint endpoint = RuntimeBundleResponse.InferenceEndpoint.of(
                config.getModel(),
                config.getBaseUrl(),
                finalUrl,
                config.getApiKey());
        if (kind == ModelType.OCR) {
            // 仅显式 ocrStyle 才下发风格字段；存量 null 与 url=null 对齐，避免部署即改语义
            OcrStyle style = config.getOcrStyle();
            if (style != null) {
                endpoint.setOcrStyle(style.configValue());
                if (style.isMultipart()) {
                    endpoint.setMultipartField(config.resolveMultipartField());
                }
            }
        }
        return endpoint;
    }

    private static String resolveInferenceUrl(ModelConfig config, ModelType kind) {
        // 存量 OCR 未显式选风格：不下发 url（端侧勿按默认 openai 直 POST）
        if (kind == ModelType.OCR && config.getOcrStyle() == null) {
            return null;
        }
        try {
            return UpstreamEndpoint.forType(config, kind).fullUrl();
        } catch (RuntimeException e) {
            log.warn("inference url resolve failed: modelId={}, kind={}, detail={}",
                    config.getId(), kind, e.getMessage());
            return null;
        }
    }

    private static List<RemoteKnowledgeResponse> toKnowledge(List<RemoteKnowledgeConnection> rows) {
        List<RemoteKnowledgeResponse> out = new ArrayList<>(rows.size());
        for (RemoteKnowledgeConnection row : rows) {
            out.add(RemoteKnowledgeResponse.of(
                    row.getId(),
                    row.getName(),
                    row.getType(),
                    row.getBaseUrl(),
                    row.getApiKey(),
                    row.isEnabled()));
        }
        return out;
    }

    private static List<RemoteMcpResponse> toMcp(List<RemoteMcpEndpoint> rows) {
        List<RemoteMcpResponse> out = new ArrayList<>(rows.size());
        for (RemoteMcpEndpoint row : rows) {
            out.add(RemoteMcpResponse.of(
                    row.getId(),
                    row.getName(),
                    row.getDescription(),
                    row.getEndpoint(),
                    row.getProtocol(),
                    row.getTimeout(),
                    row.getHeaders(),
                    row.getApiKey(),
                    McpDefaults.isEnabledStatus(row.getStatus())));
        }
        return out;
    }

    private static List<EvaluationResponse> toEvaluation(List<EvaluationConnection> rows) {
        List<EvaluationResponse> out = new ArrayList<>(rows.size());
        for (EvaluationConnection row : rows) {
            out.add(EvaluationResponse.of(
                    row.getId(),
                    row.getName(),
                    row.getType(),
                    row.getBaseUrl(),
                    row.getPublicKey(),
                    row.getSecretKey(),
                    row.isEnabled(),
                    row.getProjects()));
        }
        return out;
    }
}
