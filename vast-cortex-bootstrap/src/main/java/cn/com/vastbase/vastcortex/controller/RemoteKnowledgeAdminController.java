package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.RemoteDatasetPageResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteKnowledgeResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteKnowledgeSearchRequest;
import cn.com.vastbase.vastcortex.api.dto.RemoteKnowledgeSearchResponse;
import cn.com.vastbase.vastcortex.api.dto.RemoteKnowledgeWriteRequest;
import cn.com.vastbase.vastcortex.api.dto.ResourceProjectsRequest;
import cn.com.vastbase.vastcortex.api.dto.RetrievalConfigWrite;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteHit;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteRetrievalConfig;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/remote-knowledge")
public class RemoteKnowledgeAdminController {

    private static final String MASKED_API_KEY = "****";
    private static final String QUERY_REQUIRED = "query is required";
    private static final String DATASET_IDS_REQUIRED = "datasetIds is required";
    private static final String DATASET_IDS_TOO_MANY =
            "datasetIds size must be <= " + RemoteKnowledgeDefaults.TRIAL_SEARCH_MAX_DATASETS;

    private final RemoteKnowledgeService remoteKnowledgeService;
    private final RemoteKnowledgeRetrieveService retrieveService;

    public RemoteKnowledgeAdminController(RemoteKnowledgeService remoteKnowledgeService,
                                          RemoteKnowledgeRetrieveService retrieveService) {
        this.remoteKnowledgeService = remoteKnowledgeService;
        this.retrieveService = retrieveService;
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<RemoteKnowledgeResponse> list() {
        List<RemoteKnowledgeConnection> rows = remoteKnowledgeService.list();
        Map<String, List<String>> annotations = remoteKnowledgeService.listProjectAnnotations();
        List<RemoteKnowledgeResponse> out = new ArrayList<>(rows.size());
        for (RemoteKnowledgeConnection row : rows) {
            RemoteKnowledgeResponse response = toResponse(row, true);
            response.setProjects(annotations.getOrDefault(row.getId(), List.of()));
            out.add(response);
        }
        return out;
    }

    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{id}")
    public RemoteKnowledgeResponse get(@PathVariable String id) {
        RemoteKnowledgeResponse response = toResponse(remoteKnowledgeService.get(id), false);
        response.setProjects(remoteKnowledgeService.listProjects(id));
        return response;
    }

    /** 项目标注：admin+（未标方法默认）；manage 由角色保证。 */
    @PutMapping("/{id}/projects")
    public RemoteKnowledgeResponse saveProjects(@PathVariable String id,
                                                @Valid @RequestBody ResourceProjectsRequest request) {
        remoteKnowledgeService.saveProjects(id, request.getProjects());
        return get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RemoteKnowledgeResponse create(
            @Valid @RequestBody RemoteKnowledgeWriteRequest request,
            HttpServletRequest httpRequest) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(httpRequest);
        return toResponse(
                remoteKnowledgeService.create(toConnection(null, request), actor.getId()),
                false);
    }

    @PutMapping("/{id}")
    public RemoteKnowledgeResponse update(@PathVariable String id,
                                          @Valid @RequestBody RemoteKnowledgeWriteRequest request) {
        return toResponse(remoteKnowledgeService.update(toConnection(id, request)), false);
    }

    /** 探活只读侧能力：user 可见列表后可刷新探活，不可改登记。 */
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/{id}/probe")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void refreshProbe(@PathVariable String id) {
        remoteKnowledgeService.refreshProbe(id);
    }

    @Operation(summary = "实时列远程数据集",
            description = "分页 + 可选完整名称筛选（ragflow 精确匹配）；不走探活摘要缓存")
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{id}/datasets")
    public RemoteDatasetPageResponse listDatasets(
            @PathVariable String id,
            @RequestParam(defaultValue = "1") int page,
            // 与 RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_DEFAULT 对齐（注解须字面量）
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(required = false) String keyword) {
        RemoteDatasetQuery query = new RemoteDatasetQuery();
        query.setPage(page);
        int size = pageSize;
        if (size < 1) {
            size = RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_DEFAULT;
        }
        query.setPageSize(size);
        query.setKeyword(keyword);
        return RemoteDatasetPageResponse.of(remoteKnowledgeService.listDatasets(id, query));
    }

    @Operation(summary = "管理面检索验证", description = "可选 retrievalConfig；省略则用代码缺省；上游失败返回 502")
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/{id}/search")
    public RemoteKnowledgeSearchResponse search(
            @PathVariable String id,
            @Valid @RequestBody RemoteKnowledgeSearchRequest request) {
        String query = request.getQuery();
        if (query == null || query.isBlank()) {
            throw new VastCortexBadRequestException(QUERY_REQUIRED);
        }
        List<String> datasetIds = request.getDatasetIds();
        if (datasetIds == null || datasetIds.isEmpty()) {
            throw new VastCortexBadRequestException(DATASET_IDS_REQUIRED);
        }
        if (datasetIds.size() > RemoteKnowledgeDefaults.TRIAL_SEARCH_MAX_DATASETS) {
            throw new VastCortexBadRequestException(DATASET_IDS_TOO_MANY);
        }
        RemoteRetrievalConfig config = null;
        RetrievalConfigWrite write = request.getRetrievalConfig();
        if (write != null) {
            config = write.toDomain();
        }
        List<RemoteHit> hits = retrieveService.retrieve(id, datasetIds, query.trim(), config);
        return RemoteKnowledgeSearchResponse.of(hits);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        remoteKnowledgeService.delete(id);
    }

    private static RemoteKnowledgeConnection toConnection(String id, RemoteKnowledgeWriteRequest request) {
        RemoteKnowledgeConnection row = new RemoteKnowledgeConnection();
        row.setId(id);
        row.setName(request.getName().trim());
        row.setType(request.getType());
        row.setBaseUrl(request.getBaseUrl().trim());
        row.setApiKey(request.getApiKey());
        boolean enabled = true;
        if (request.getEnabled() != null) {
            enabled = request.getEnabled();
        }
        row.setEnabled(enabled);
        return row;
    }

    private static RemoteKnowledgeResponse toResponse(RemoteKnowledgeConnection row, boolean maskKey) {
        String apiKey = row.getApiKey();
        if (maskKey) {
            apiKey = MASKED_API_KEY;
        }
        return RemoteKnowledgeResponse.from(row, apiKey);
    }
}
