package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.LlmModelResponse;
import cn.com.vastbase.vastcortex.api.dto.ModelCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.ModelUpdateRequest;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.service.ModelAdminService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import cn.com.vastbase.vastcortex.llm.support.SecretWriteGuard;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 统一模型管理面（{@code /api/v1/admin/models/**}）。
 */
@Tag(name = "模型管理", description = "模型目录的注册、查询、修改、删除与连通性测试。"
        + "系统模型指定见 /api/v1/admin/system-models。需用户 JWT 或业务 API Key 鉴权（缺失或无效返回 401）。")
@SecurityRequirement(name = "bearerAuth")
@SecurityRequirement(name = "apiKeyAuth")
@RestController
@RequestMapping("/api/v1/admin/models")
public class ModelAdminController {

    private static final String TYPE_CHAT = "chat";
    private static final String TYPE_EMBEDDING = "embedding";
    private static final String TYPE_RERANK = "rerank";
    private static final String TYPE_OCR = "ocr";

    private final ModelAdminService modelAdminService;
    private final SystemModelService systemModelService;
    private final ModelConnectionResolver connectionResolver;

    public ModelAdminController(ModelAdminService modelAdminService,
                                SystemModelService systemModelService,
                                ModelConnectionResolver connectionResolver) {
        this.modelAdminService = modelAdminService;
        this.systemModelService = systemModelService;
        this.connectionResolver = connectionResolver;
    }

    @Operation(summary = "查询模型列表", description = "可选 type 过滤；省略则返回 chat + embedding（API Key 脱敏）")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "400", description = "type 非法"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<LlmModelResponse> list(
            @RequestParam(value = "type", required = false)
            @Parameter(description = "模型类型：chat 或 embedding，可空表示全量") String type) {
        List<ModelConfig> configs;
        if (StringUtils.isBlank(type)) {
            configs = new ArrayList<>();
            configs.addAll(modelAdminService.list(ModelType.CHAT));
            configs.addAll(modelAdminService.list(ModelType.EMBEDDING));
            configs.addAll(modelAdminService.list(ModelType.RERANK));
            configs.addAll(modelAdminService.list(ModelType.OCR));
        } else {
            configs = modelAdminService.list(parseManagedType(type));
        }
        Set<String> activeIds = activeModelIds();
        List<LlmModelResponse> out = new ArrayList<>(configs.size());
        for (ModelConfig cfg : configs) {
            out.add(toResponse(cfg, activeIds));
        }
        return out;
    }

    @Operation(summary = "查询单个模型", description = "按 id 查询；可选 type 校验类型匹配")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "400", description = "type 非法"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "模型不存在或类型不匹配"),
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{id}")
    public LlmModelResponse get(
            @PathVariable @Parameter(description = "模型 ID") String id,
            @RequestParam(value = "type", required = false)
            @Parameter(description = "可选，传入则校验模型类型") String type) {
        return toResponse(load(id, type));
    }

    @Operation(summary = "注册模型", description = "body.modelType 必填（仅认 body）")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "创建成功"),
            @ApiResponse(responseCode = "400", description = "请求参数校验失败"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
    })
    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping
    public LlmModelResponse create(@Valid @RequestBody ModelCreateRequest request) {
        return toResponse(modelAdminService.create(toConfig(request)));
    }

    @Operation(summary = "修改模型", description = "部分更新；不可变更 modelType")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新成功"),
            @ApiResponse(responseCode = "400", description = "请求参数校验失败或企图改类型"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "模型不存在或类型不匹配"),
    })
    @RequireRoles(UserRole.SUPERADMIN)
    @PutMapping("/{id}")
    public LlmModelResponse update(
            @PathVariable @Parameter(description = "模型 ID") String id,
            @RequestParam(value = "type", required = false)
            @Parameter(description = "可选，传入则校验模型类型") String type,
            @Valid @RequestBody ModelUpdateRequest request) {
        ModelConfig existing = load(id, type);
        if (StringUtils.isNotBlank(request.getModelType())) {
            ModelType bodyType = parseManagedType(request.getModelType());
            ModelType existingType = existing.getModelType() == null ? ModelType.CHAT : existing.getModelType();
            if (bodyType != existingType) {
                throw new VastCortexBadRequestException(
                        "cannot change modelType; existing=" + existingType.configValue()
                                + ", requested=" + bodyType.configValue());
            }
        }
        request.applyCommonUpdate(existing);
        ModelType existingType = existing.getModelType() == null ? ModelType.CHAT : existing.getModelType();
        if (existingType.isChat()) {
            if (request.getTemperature() != null) {
                existing.setTemperature(request.getTemperature());
            }
            if (request.getContextWindowTokens() != null) {
                Integer window = request.getContextWindowTokens();
                existing.setContextWindowTokens(window > 0 ? window : null);
            }
        } else if (existingType == ModelType.EMBEDDING) {
            // 已指定为系统 embedding 的目录项 dimensions 不可变：向量索引按其维度建表，改动会静默失配
            Optional<ModelConfig> assignedEmb = systemModelService.assigned(SystemModelAliases.EMBEDDING);
            boolean isSystemEmbedding = false;
            if (assignedEmb.isPresent()) {
                isSystemEmbedding = id.equals(assignedEmb.get().getId());
            }
            if (isSystemEmbedding
                    && request.getDimensions() != null
                    && !request.getDimensions().equals(existing.getDimensions())) {
                throw new VastCortexBadRequestException(
                        "cannot change dimensions of the system embedding model; assign another embedding"
                                + " alias first: existing=" + existing.getDimensions()
                                + ", requested=" + request.getDimensions());
            }
            if (request.getDimensions() != null) {
                existing.setDimensions(request.getDimensions());
            }
        }
        return toResponse(modelAdminService.update(existing));
    }

    @Operation(summary = "删除模型", description = "删除目录模型；若被系统别名引用会先摘掉引用")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "删除成功"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "模型不存在或类型不匹配"),
    })
    @RequireRoles(UserRole.SUPERADMIN)
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @PathVariable @Parameter(description = "模型 ID") String id,
            @RequestParam(value = "type", required = false)
            @Parameter(description = "可选，传入则校验模型类型") String type) {
        ModelConfig cfg = load(id, type);
        ModelType modelType = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        modelAdminService.delete(id, modelType);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }

    @Operation(summary = "测试模型连通性", description = "按配置类型发起连通性探测")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "连通性测试通过"),
            @ApiResponse(responseCode = "401", description = "JWT 或 API Key 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "模型不存在或类型不匹配"),
            @ApiResponse(responseCode = "422", description = "连通性测试失败"),
    })
    @RequireRoles(UserRole.SUPERADMIN)
    @PostMapping("/{id}/test")
    public Map<String, Object> test(
            @PathVariable @Parameter(description = "模型 ID") String id,
            @RequestParam(value = "type", required = false)
            @Parameter(description = "可选，传入则校验模型类型") String type) {
        ModelConfig cfg = load(id, type);
        ModelType modelType = cfg.getModelType() == null ? ModelType.CHAT : cfg.getModelType();
        var result = modelAdminService.test(id, modelType);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("modelId", id);
        body.put("status", result.isSuccess() ? "ok" : "failed");
        body.put("probeStatus", result.getProbeStatus().name());
        if (result.getMessage() != null) {
            body.put("message", result.getMessage());
        }
        if (result.getLastProbeAt() != null) {
            body.put("lastProbeAt", result.getLastProbeAt().toString());
        }
        return body;
    }

    private ModelConfig load(String id, String typeQuery) {
        if (StringUtils.isBlank(typeQuery)) {
            return modelAdminService.get(id);
        }
        return modelAdminService.get(id, parseManagedType(typeQuery));
    }

    /**
     * 回填兼容字段：{@code active} 按系统主别名；{@code baseUrl} 从供应商灌入。
     * {@code apiKey} 只反映目录是否有独立密钥（有则掩码，无则空），不明文回显。
     */
    private LlmModelResponse toResponse(ModelConfig cfg) {
        return toResponse(cfg, activeModelIds());
    }

    private LlmModelResponse toResponse(ModelConfig cfg, Set<String> activeIds) {
        String id = cfg.getId();
        boolean active = id != null && activeIds.contains(id);
        LlmModelResponse view = LlmModelResponse.from(cfg, active);
        ModelConfig withConnection = connectionResolver.attach(cfg);
        view.setBaseUrl(withConnection.getBaseUrl());
        return view;
    }

    private Set<String> activeModelIds() {
        Set<String> ids = new HashSet<>();
        addAssignedId(ids, SystemModelAliases.DEFAULT);
        addAssignedId(ids, SystemModelAliases.EMBEDDING);
        addAssignedId(ids, SystemModelAliases.RERANK);
        addAssignedId(ids, SystemModelAliases.OCR);
        return ids;
    }

    private void addAssignedId(Set<String> ids, String alias) {
        Optional<ModelConfig> assigned = systemModelService.assigned(alias);
        if (assigned.isEmpty()) {
            return;
        }
        String id = assigned.get().getId();
        if (StringUtils.isNotBlank(id)) {
            ids.add(id);
        }
    }

    private static ModelConfig toConfig(ModelCreateRequest req) {
        ModelType type = parseManagedType(req.getModelType());
        // 严格解析：拼错的 pathStyle 直接 400，避免静默回落 auto 后 404 难排查
        PathStyle pathStyle = PathStyle.parseStrict(req.getPathStyle());
        if (type.isChat()) {
            return chatConfig(req, pathStyle);
        }
        return inferenceConfig(req, type, pathStyle);
    }

    private static ModelConfig inferenceConfig(ModelCreateRequest req, ModelType type, PathStyle pathStyle) {
        Integer dimensions = null;
        if (type == ModelType.EMBEDDING) {
            dimensions = req.getDimensions();
        }
        ModelConfig cfg = new ModelConfig(
                req.getId(),
                req.getName(),
                type,
                req.getBaseUrl(),
                SecretWriteGuard.normalizeIncoming(req.getApiKey()),
                req.getModel(),
                null,
                dimensions);
        cfg.setPathStyle(pathStyle);
        if (type == ModelType.OCR) {
            OcrStyle ocrStyle = OcrStyle.parseStrict(req.getOcrStyle());
            // 新建默认 openai
            cfg.setOcrStyle(ocrStyle == null ? OcrStyle.OPENAI : ocrStyle);
            cfg.setMultipartField(req.getMultipartField());
        }
        applyCatalogFields(cfg, req);
        return cfg;
    }

    private static ModelConfig chatConfig(ModelCreateRequest req, PathStyle pathStyle) {
        ModelConfig cfg = new ModelConfig(
                req.getId(),
                req.getName(),
                ModelType.CHAT,
                req.getBaseUrl(),
                SecretWriteGuard.normalizeIncoming(req.getApiKey()),
                req.getModel(),
                req.getTemperature(),
                null);
        cfg.setPathStyle(pathStyle);
        Integer window = req.getContextWindowTokens();
        if (window != null && window > 0) {
            cfg.setContextWindowTokens(window);
        }
        applyCatalogFields(cfg, req);
        return cfg;
    }

    private static void applyCatalogFields(ModelConfig cfg, ModelCreateRequest req) {
        cfg.setProviderId(req.getProviderId());
        if (req.getVision() != null) {
            cfg.setVision(req.getVision());
        }
        if (req.getEnabled() != null) {
            cfg.setEnabled(req.getEnabled());
        }
    }

    /**
     * 管理面接受 chat / embedding / rerank / ocr。后两种只登记连接，不在本进程调用。
     */
    private static ModelType parseManagedType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new VastCortexBadRequestException("modelType is required");
        }
        String normalized = raw.trim().toLowerCase();
        return switch (normalized) {
            case TYPE_CHAT -> ModelType.CHAT;
            case TYPE_EMBEDDING -> ModelType.EMBEDDING;
            case TYPE_RERANK -> ModelType.RERANK;
            case TYPE_OCR -> ModelType.OCR;
            default -> throw new VastCortexBadRequestException("unsupported modelType=" + raw);
        };
    }
}
