package cn.com.vastbase.vastcortex.service.impl;

import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse;
import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse.ResourceItemView;
import cn.com.vastbase.vastcortex.service.ProjectResourceMatrixService;
import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class ProjectResourceMatrixServiceImpl implements ProjectResourceMatrixService {

    private final ApiKeyService apiKeyService;
    private final ProjectModelOverrideService projectModelOverrideService;
    private final RemoteKnowledgeService remoteKnowledgeService;
    private final RemoteMcpService remoteMcpService;
    private final EvaluationService evaluationService;

    public ProjectResourceMatrixServiceImpl(ApiKeyService apiKeyService,
                                            ProjectModelOverrideService projectModelOverrideService,
                                            RemoteKnowledgeService remoteKnowledgeService,
                                            RemoteMcpService remoteMcpService,
                                            EvaluationService evaluationService) {
        this.apiKeyService = apiKeyService;
        this.projectModelOverrideService = projectModelOverrideService;
        this.remoteKnowledgeService = remoteKnowledgeService;
        this.remoteMcpService = remoteMcpService;
        this.evaluationService = evaluationService;
    }

    @Override
    public List<ProjectMatrixResponse> rows() {
        List<ApiKeyRecord> keys = new ArrayList<>(apiKeyService.list());
        if (keys.isEmpty()) {
            return List.of();
        }
        keys.sort(Comparator.comparing(ApiKeyRecord::getName));

        Map<String, ProjectModelOverrides> overrides = new HashMap<>(16);
        for (ProjectModelOverrides row : projectModelOverrideService.listAll()) {
            overrides.put(row.getProject(), row);
        }
        Map<String, List<String>> knowledgeAnnotations = remoteKnowledgeService.listProjectAnnotations();
        Map<String, List<String>> mcpAnnotations = remoteMcpService.listProjectAnnotations();
        List<RemoteKnowledgeConnection> knowledgeRows = remoteKnowledgeService.listQuiet();
        List<RemoteMcpEndpoint> mcpRows = remoteMcpService.listQuiet();
        List<EvaluationConnection> evaluationRows = evaluationService.listQuiet();

        List<ProjectMatrixResponse> out = new ArrayList<>(keys.size());
        for (ApiKeyRecord key : keys) {
            out.add(ProjectMatrixResponse.of(
                    key.getName(),
                    key.getId(),
                    overrides.get(key.getName()),
                    knowledgeForProject(knowledgeRows, knowledgeAnnotations, key.getName()),
                    mcpForProject(mcpRows, mcpAnnotations, key.getName()),
                    evaluationForProject(evaluationRows, key.getName())));
        }
        return out;
    }

    @Override
    public Optional<ProjectMatrixResponse> rowOf(String project) {
        for (ProjectMatrixResponse row : rows()) {
            if (row.getProject().equals(project)) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }

    /**
     * 矩阵知识列只收启用项，与 runtime {@code listEnabled()} 口径对齐；
     * 停用项仍保留项目标注，但不进入管理面可用清单。
     */
    private static List<ResourceItemView> knowledgeForProject(List<RemoteKnowledgeConnection> rows,
                                                              Map<String, List<String>> annotations,
                                                              String project) {
        List<ResourceItemView> out = new ArrayList<>();
        for (RemoteKnowledgeConnection row : rows) {
            if (!row.isEnabled()) {
                continue;
            }
            if (visibleToProject(annotations, row.getId(), project)) {
                out.add(ResourceItemView.of(row.getName(), true));
            }
        }
        return out;
    }

    /** 矩阵 MCP 列只收 status=enabled，与 runtime 下发口径对齐。 */
    private static List<ResourceItemView> mcpForProject(List<RemoteMcpEndpoint> rows,
                                                        Map<String, List<String>> annotations,
                                                        String project) {
        List<ResourceItemView> out = new ArrayList<>();
        for (RemoteMcpEndpoint row : rows) {
            if (!McpDefaults.STATUS_ENABLED.equals(row.getStatus())) {
                continue;
            }
            if (visibleToProject(annotations, row.getId(), project)) {
                out.add(ResourceItemView.of(row.getName(), true));
            }
        }
        return out;
    }

    /** 矩阵评测列只收启用绑定。 */
    private static List<ResourceItemView> evaluationForProject(List<EvaluationConnection> rows,
                                                               String project) {
        List<ResourceItemView> out = new ArrayList<>();
        for (EvaluationConnection row : rows) {
            if (!row.isEnabled()) {
                continue;
            }
            if (row.getProjects().contains(project)) {
                out.add(ResourceItemView.of(row.getName(), true));
            }
        }
        return out;
    }

    /** 无标注 → 全项目可见；有标注 → 仅列表内项目（与 Runtime 下发切片一致）。 */
    private static boolean visibleToProject(Map<String, List<String>> annotations,
                                            String resourceId,
                                            String project) {
        List<String> projects = annotations.get(resourceId);
        if (projects == null || projects.isEmpty()) {
            return true;
        }
        return projects.contains(project);
    }
}
