package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.entity.ProjectChatOverride;
import cn.com.vastbase.vastcortex.llm.entity.ProjectInferenceOverride;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectChatOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectInferenceOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.SystemModelMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class SystemModelServiceImpl implements SystemModelService {

    private final SystemModelMapper mapper;
    private final ProjectChatOverrideMapper chatOverrideMapper;
    private final ProjectInferenceOverrideMapper inferenceOverrideMapper;
    private final ModelConfigService modelConfigService;
    private final ConfigRevisionService configRevisionService;
    private final ModelConnectionResolver connectionResolver;
    private final ApplicationEventPublisher eventPublisher;

    public SystemModelServiceImpl(SystemModelMapper mapper,
                                  ProjectChatOverrideMapper chatOverrideMapper,
                                  ProjectInferenceOverrideMapper inferenceOverrideMapper,
                                  ModelConfigService modelConfigService,
                                  ConfigRevisionService configRevisionService,
                                  ModelConnectionResolver connectionResolver,
                                  ApplicationEventPublisher eventPublisher) {
        this.mapper = mapper;
        this.chatOverrideMapper = chatOverrideMapper;
        this.inferenceOverrideMapper = inferenceOverrideMapper;
        this.modelConfigService = modelConfigService;
        this.configRevisionService = configRevisionService;
        this.connectionResolver = connectionResolver;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public List<SystemModel> list() {
        Map<String, SystemModel> stored = new LinkedHashMap<>();
        for (SystemModel row : listRows()) {
            stored.put(row.getAlias(), row);
        }
        List<SystemModel> out = new ArrayList<>();
        for (SystemModelAliases.Reserved reserved : SystemModelAliases.all()) {
            SystemModel row = stored.remove(reserved.getAlias());
            if (row == null) {
                out.add(placeholder(reserved));
            } else {
                // 读路径也用代码里的保留定义，避免脏数据把 vision 的看图要求冲掉
                String description = row.getDescription();
                if (description == null || description.isBlank()) {
                    description = reserved.getDescription();
                }
                out.add(new SystemModel(
                        reserved.getAlias(),
                        reserved.getKind(),
                        reserved.isRequiresVision(),
                        description,
                        row.getModelId(),
                        row.getFallbacks()));
            }
        }
        out.addAll(stored.values());
        return out;
    }

    @Override
    public Optional<ModelConfig> assigned(String alias) {
        SystemModel row = mapper.selectById(alias);
        if (row == null) {
            return Optional.empty();
        }
        return usableModel(row.getModelId());
    }

    @Override
    public List<String> aliases() {
        List<SystemModel> rows = list();
        Set<String> modelIds = new LinkedHashSet<>();
        for (SystemModel row : rows) {
            if (row.getKind() != SystemModelKind.CHAT) {
                continue;
            }
            if (row.getModelId() != null && !row.getModelId().isBlank()) {
                modelIds.add(row.getModelId());
            }
        }
        Map<String, ModelConfig> byId = indexUsableModels(modelIds);
        List<String> aliases = new ArrayList<>();
        for (SystemModel row : rows) {
            if (row.getKind() != SystemModelKind.CHAT) {
                continue;
            }
            if (row.getModelId() == null || row.getModelId().isBlank()) {
                continue;
            }
            if (!byId.containsKey(row.getModelId())) {
                continue;
            }
            aliases.add(row.getAlias());
        }
        return aliases;
    }

    @Override
    public List<ModelConfig> gatewayChain(String alias) {
        String normalized = SystemModelAliases.normalize(alias);
        SystemModel found = mapper.selectById(normalized);
        SystemModelAliases.Reserved reserved = SystemModelAliases.find(normalized);

        SystemModelKind kind;
        boolean requiresVision;
        if (reserved != null) {
            kind = reserved.getKind();
            requiresVision = reserved.isRequiresVision();
        } else if (found != null) {
            kind = found.getKind();
            requiresVision = found.isRequiresVision();
        } else {
            throw new VastCortexBadRequestException("unknown model alias: " + normalized);
        }

        if (kind != SystemModelKind.CHAT) {
            throw new VastCortexBadRequestException("model alias is not a chat alias: " + normalized);
        }
        if (found == null || !found.hasModel()) {
            return List.of();
        }

        List<ModelConfig> chain = new ArrayList<>();
        appendIfUsable(chain, found.getModelId(), kind, requiresVision);
        for (String fallbackId : found.getFallbacks()) {
            appendIfUsable(chain, fallbackId, kind, requiresVision);
        }
        return chain;
    }

    @Override
    public List<ModelConfig> gatewayChain(String alias, String project) {
        String normalized = SystemModelAliases.normalize(alias);
        if (project != null && !project.isBlank() && isChatOverrideKey(normalized)) {
            ProjectChatOverride override = chatOverrideMapper.selectOne(
                    Wrappers.<ProjectChatOverride>lambdaQuery()
                            .eq(ProjectChatOverride::getProjectName, project)
                            .eq(ProjectChatOverride::getAlias, normalized));
            if (override != null) {
                // 覆盖存在：解析目标场景链。target_alias 不建外键（同 inference 的 model_id），
                // 场景被删后覆盖行留存——这里表现为 unknown alias 报错或链为空，
                // 两者都按别名不可用处理，不回退全局。
                List<ModelConfig> chain = gatewayChain(override.getTargetAlias());
                if (SystemModelAliases.VISION.equals(normalized)) {
                    // vision 键：目标场景链还要按可看图过滤——写入后模型丢掉看图能力时
                    // 链为空按别名不可用报错，不把不可看图的模型静默派给 vision 调用
                    List<ModelConfig> visionOnly = new ArrayList<>(chain.size());
                    for (ModelConfig config : chain) {
                        if (config.isVision()) {
                            visionOnly.add(config);
                        }
                    }
                    return visionOnly;
                }
                return chain;
            }
        }
        return gatewayChain(normalized);
    }

    private static boolean isChatOverrideKey(String alias) {
        return SystemModelAliases.DEFAULT.equals(alias) || SystemModelAliases.VISION.equals(alias);
    }

    @Override
    public Optional<ModelConfig> usableCatalogModel(String modelId) {
        return usableModel(modelId);
    }

    @Override
    public Optional<ModelConfig> assignedForProject(String inferenceAlias, String project) {
        String normalized = SystemModelAliases.normalize(inferenceAlias);
        SystemModelAliases.Reserved reserved = SystemModelAliases.find(normalized);
        if (reserved == null || reserved.getKind() == SystemModelKind.CHAT) {
            throw new VastCortexBadRequestException("not an inference alias: " + normalized);
        }
        if (project != null && !project.isBlank()) {
            ProjectInferenceOverride override = inferenceOverrideMapper.selectOne(
                    Wrappers.<ProjectInferenceOverride>lambdaQuery()
                            .eq(ProjectInferenceOverride::getProjectName, project)
                            .eq(ProjectInferenceOverride::getKind, reserved.getKind().value()));
            if (override != null) {
                // 覆盖失效返回空：embedding 与知识库索引必须匹配，静默回退默认等于悄悄换模型
                return usableModel(override.getModelId());
            }
        }
        return assigned(normalized);
    }

    @Override
    public void assign(SystemModelSpec spec) {
        SystemModelSpec toSave = mergeDescriptionForUpdate(spec);
        if (toSave.hasModel()) {
            requireAssignable(toSave, toSave.getModelId());
        }
        for (String fallbackId : toSave.getFallbacks()) {
            requireAssignable(toSave, fallbackId);
        }
        String previousEmbeddingModelId = currentEmbeddingModelId();
        saveSpec(toSave);
        configRevisionService.increment();
        publishEmbeddingChangeIfNeeded(previousEmbeddingModelId, toSave);
    }

    @Override
    public void create(SystemModelSpec spec) {
        String alias = spec.getAlias();
        if (SystemModelAliases.isReserved(alias)) {
            throw new VastCortexBadRequestException(
                    "reserved alias cannot be created via create API: " + alias);
        }
        SystemModel existing = mapper.selectById(alias);
        if (existing != null) {
            throw new VastCortexConflictException("model alias already exists: " + alias);
        }
        assign(spec);
    }

    @Override
    public void remove(String alias) {
        String normalized = SystemModelAliases.normalize(alias);
        String previousEmbeddingModelId = currentEmbeddingModelId();
        mapper.deleteById(normalized);
        configRevisionService.increment();
        if (SystemModelAliases.EMBEDDING.equals(normalized)
                && previousEmbeddingModelId != null
                && !previousEmbeddingModelId.isBlank()) {
            eventPublisher.publishEvent(
                    new SystemEmbeddingAssignmentChangedEvent(previousEmbeddingModelId, null));
        }
    }

    @Override
    public void releaseModel(String modelId) {
        String previousEmbeddingModelId = currentEmbeddingModelId();
        clearReferencing(modelId);
        configRevisionService.increment();
        if (previousEmbeddingModelId != null && previousEmbeddingModelId.equals(modelId)) {
            eventPublisher.publishEvent(
                    new SystemEmbeddingAssignmentChangedEvent(previousEmbeddingModelId, null));
        }
    }

    /** 原 Repository.save 上移：UPDATE-then-INSERT（H2 不支持 ON CONFLICT，设计 D3）。 */
    private void saveSpec(SystemModelSpec spec) {
        SystemModel row = new SystemModel(
                spec.getAlias(),
                spec.getKind(),
                spec.isRequiresVision(),
                spec.getDescription(),
                spec.getModelId(),
                spec.getFallbacks());
        row.setUpdatedAt(Instant.now());
        int updated = mapper.updateById(row);
        if (updated == 0) {
            row.setUpdatedAt(null);
            mapper.insert(row);
        }
    }

    /** 原 Repository.clearReferencing 上移。 */
    private void clearReferencing(String modelId) {
        if (modelId == null || modelId.isBlank()) {
            return;
        }
        for (SystemModel row : listRows()) {
            if (modelId.equals(row.getModelId())) {
                mapper.clearModel(row.getAlias(), List.of());
                continue;
            }
            if (row.getFallbacks() == null || !row.getFallbacks().contains(modelId)) {
                continue;
            }
            List<String> next = new ArrayList<>();
            for (String fallbackId : row.getFallbacks()) {
                if (!modelId.equals(fallbackId)) {
                    next.add(fallbackId);
                }
            }
            mapper.replaceFallbacks(row.getAlias(), next);
        }
    }

    private List<SystemModel> listRows() {
        return mapper.selectList(Wrappers.<SystemModel>lambdaQuery()
                .orderByAsc(SystemModel::getAlias));
    }

    private String currentEmbeddingModelId() {
        SystemModel row = mapper.selectById(SystemModelAliases.EMBEDDING);
        if (row == null) {
            return null;
        }
        String modelId = row.getModelId();
        if (modelId == null || modelId.isBlank()) {
            return null;
        }
        return modelId;
    }

    private void publishEmbeddingChangeIfNeeded(String previousEmbeddingModelId, SystemModelSpec saved) {
        if (!SystemModelAliases.EMBEDDING.equals(saved.getAlias())) {
            return;
        }
        String nextId = saved.hasModel() ? saved.getModelId() : null;
        if (Objects.equals(previousEmbeddingModelId, nextId)) {
            return;
        }
        eventPublisher.publishEvent(
                new SystemEmbeddingAssignmentChangedEvent(previousEmbeddingModelId, nextId));
    }

    /**
     * 请求未传 description 时：已有行保留原值；新建保留别名回填内置描述。
     */
    private SystemModelSpec mergeDescriptionForUpdate(SystemModelSpec spec) {
        if (spec.getDescription() != null) {
            return spec;
        }
        SystemModel existing = mapper.selectById(spec.getAlias());
        String description = null;
        if (existing != null && existing.getDescription() != null
                && !existing.getDescription().isBlank()) {
            description = existing.getDescription();
        } else {
            SystemModelAliases.Reserved reserved = SystemModelAliases.find(spec.getAlias());
            if (reserved != null) {
                description = reserved.getDescription();
            }
        }
        return SystemModelSpec.of(
                spec.getAlias(),
                spec.getKind(),
                spec.isRequiresVision(),
                description,
                spec.getModelId(),
                spec.getFallbacks());
    }

    private static SystemModel placeholder(SystemModelAliases.Reserved reserved) {
        return new SystemModel(
                reserved.getAlias(),
                reserved.getKind(),
                reserved.isRequiresVision(),
                reserved.getDescription(),
                null,
                List.of());
    }

    private Map<String, ModelConfig> indexUsableModels(Set<String> modelIds) {
        Map<String, ModelConfig> byId = new LinkedHashMap<>();
        if (modelIds.isEmpty()) {
            return byId;
        }
        List<ModelConfig> rows = modelConfigService.findByIds(modelIds);
        for (ModelConfig row : rows) {
            ModelConfig attached = connectionResolver.attach(row);
            if (!attached.isEnabled()) {
                continue;
            }
            byId.put(attached.getId(), attached);
        }
        return byId;
    }

    private Optional<ModelConfig> usableModel(String modelId) {
        if (modelId == null || modelId.isBlank()) {
            return Optional.empty();
        }
        Optional<ModelConfig> found = modelConfigService.findById(modelId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        ModelConfig attached = connectionResolver.attach(found.get());
        if (!attached.isEnabled()) {
            return Optional.empty();
        }
        return Optional.of(attached);
    }

    private void appendIfUsable(List<ModelConfig> chain, String modelId, SystemModelKind kind, boolean requiresVision) {
        Optional<ModelConfig> found = usableModel(modelId);
        if (found.isEmpty()) {
            return;
        }
        ModelConfig model = found.get();
        if (!matches(kind, requiresVision, model)) {
            return;
        }
        chain.add(model);
    }

    private void requireAssignable(SystemModelSpec spec, String modelId) {
        Optional<ModelConfig> found = modelConfigService.findById(modelId);
        if (found.isEmpty()) {
            throw new VastCortexNotFoundException("model not found: " + modelId);
        }
        ModelConfig model = found.get();
        if (!model.isEnabled()) {
            throw new VastCortexBadRequestException("model is disabled: " + modelId);
        }
        if (!matches(spec.getKind(), spec.isRequiresVision(), model)) {
            throw new VastCortexBadRequestException("model cannot be assigned to " + spec.getAlias());
        }
    }

    private static boolean matches(SystemModelKind kind, boolean requiresVision, ModelConfig model) {
        ModelType type = model.getModelType() == null ? ModelType.CHAT : model.getModelType();
        if (type != kind.requiredModelType()) {
            return false;
        }
        return !requiresVision || model.isVision();
    }
}
