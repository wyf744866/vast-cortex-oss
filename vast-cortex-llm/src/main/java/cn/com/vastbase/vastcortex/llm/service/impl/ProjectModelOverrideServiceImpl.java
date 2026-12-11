package cn.com.vastbase.vastcortex.llm.service.impl;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.entity.ProjectChatOverride;
import cn.com.vastbase.vastcortex.llm.entity.ProjectInferenceOverride;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectChatOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectInferenceOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.SystemModelMapper;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
public class ProjectModelOverrideServiceImpl implements ProjectModelOverrideService {

    private final ProjectChatOverrideMapper chatMapper;
    private final ProjectInferenceOverrideMapper inferenceMapper;
    private final SystemModelMapper systemModelMapper;
    private final SystemModelService systemModelService;
    private final ConfigRevisionService configRevisionService;

    public ProjectModelOverrideServiceImpl(ProjectChatOverrideMapper chatMapper,
                                           ProjectInferenceOverrideMapper inferenceMapper,
                                           SystemModelMapper systemModelMapper,
                                           SystemModelService systemModelService,
                                           ConfigRevisionService configRevisionService) {
        this.chatMapper = chatMapper;
        this.inferenceMapper = inferenceMapper;
        this.systemModelMapper = systemModelMapper;
        this.systemModelService = systemModelService;
        this.configRevisionService = configRevisionService;
    }

    @Override
    public List<ProjectModelOverrides> listAll() {
        Map<String, Builder> byProject = new LinkedHashMap<>();
        for (ProjectChatOverride row : listChatRows()) {
            byProject.computeIfAbsent(row.getProject(), Builder::new).chat(row.getAlias(), row.getTargetAlias());
        }
        for (ProjectInferenceOverride row : listInferenceRows()) {
            byProject.computeIfAbsent(row.getProject(), Builder::new).inference(row.getKind(), row.getModelId());
        }
        List<ProjectModelOverrides> out = new ArrayList<>(byProject.size());
        for (Builder builder : byProject.values()) {
            out.add(builder.build());
        }
        return out;
    }

    @Override
    public ProjectModelOverrides listByProject(String project) {
        Builder builder = new Builder(project);
        for (ProjectChatOverride row : listChatRows()) {
            if (project.equals(row.getProject())) {
                builder.chat(row.getAlias(), row.getTargetAlias());
            }
        }
        for (ProjectInferenceOverride row : listInferenceRows()) {
            if (project.equals(row.getProject())) {
                builder.inference(row.getKind(), row.getModelId());
            }
        }
        return builder.build();
    }

    /** 五键连续落库，任一键校验失败必须整体回滚，不能留半行。 */
    @Override
    @Transactional
    public ProjectModelOverrides save(String project, ProjectModelOverrideWrite write) {
        if (project == null || project.isBlank()) {
            throw new VastCortexBadRequestException("project is required");
        }
        String trimmed = project.trim();
        if (chatMapper.projectExists(trimmed) == 0) {
            throw new VastCortexBadRequestException("unknown project: " + trimmed);
        }
        boolean inferenceChanged = false;
        saveChat(trimmed, SystemModelAliases.DEFAULT, write.getDefaultTarget(), false);
        saveChat(trimmed, SystemModelAliases.VISION, write.getVisionTarget(), true);
        inferenceChanged |= saveInference(SystemModelAliases.EMBEDDING, write.getEmbeddingModel(), trimmed);
        inferenceChanged |= saveInference(SystemModelAliases.RERANK, write.getRerankModel(), trimmed);
        inferenceChanged |= saveInference(SystemModelAliases.OCR, write.getOcrModel(), trimmed);
        if (inferenceChanged) {
            configRevisionService.increment();
        }
        return listByProject(trimmed);
    }

    private List<ProjectChatOverride> listChatRows() {
        return chatMapper.selectList(Wrappers.<ProjectChatOverride>lambdaQuery()
                .orderByAsc(ProjectChatOverride::getProjectName)
                .orderByAsc(ProjectChatOverride::getAlias));
    }

    private List<ProjectInferenceOverride> listInferenceRows() {
        return inferenceMapper.selectList(Wrappers.<ProjectInferenceOverride>lambdaQuery()
                .orderByAsc(ProjectInferenceOverride::getProjectName)
                .orderByAsc(ProjectInferenceOverride::getKind));
    }

    private void saveChat(String project, String alias, String rawTarget, boolean requiresVision) {
        if (rawTarget == null || rawTarget.isBlank()) {
            chatMapper.delete(Wrappers.<ProjectChatOverride>lambdaQuery()
                    .eq(ProjectChatOverride::getProjectName, project)
                    .eq(ProjectChatOverride::getAlias, alias));
            return;
        }
        String target = requireScenarioTarget(alias, rawTarget, requiresVision);
        upsertChat(project, alias, target);
    }

    /** UPDATE-then-INSERT（设计 D3；复合主键无 @TableId，update 走 Wrapper）。 */
    private void upsertChat(String project, String alias, String targetAlias) {
        int updated = chatMapper.update(null, Wrappers.<ProjectChatOverride>lambdaUpdate()
                .set(ProjectChatOverride::getTargetAlias, targetAlias)
                .eq(ProjectChatOverride::getProjectName, project)
                .eq(ProjectChatOverride::getAlias, alias));
        if (updated == 0) {
            chatMapper.insert(new ProjectChatOverride(project, alias, targetAlias));
        }
    }

    /**
     * @return 该 inference 键的覆盖是否实际变化（revision 判据：包内容变没变）
     */
    private boolean saveInference(String kind, String rawModelId, String project) {
        if (rawModelId == null || rawModelId.isBlank()) {
            boolean existed = findInference(project, kind) != null;
            inferenceMapper.delete(Wrappers.<ProjectInferenceOverride>lambdaQuery()
                    .eq(ProjectInferenceOverride::getProjectName, project)
                    .eq(ProjectInferenceOverride::getKind, kind));
            return existed;
        }
        ModelConfig model = requireInferenceModel(kind, rawModelId);
        ProjectInferenceOverride existing = findInference(project, kind);
        boolean changed = existing == null || !Objects.equals(existing.getModelId(), model.getId());
        upsertInference(project, kind, model.getId());
        return changed;
    }

    /** UPDATE-then-INSERT（设计 D3）。 */
    private void upsertInference(String project, String kind, String modelId) {
        int updated = inferenceMapper.update(null, Wrappers.<ProjectInferenceOverride>lambdaUpdate()
                .set(ProjectInferenceOverride::getModelId, modelId)
                .eq(ProjectInferenceOverride::getProjectName, project)
                .eq(ProjectInferenceOverride::getKind, kind));
        if (updated == 0) {
            inferenceMapper.insert(new ProjectInferenceOverride(project, kind, modelId));
        }
    }

    private ProjectInferenceOverride findInference(String project, String kind) {
        return inferenceMapper.selectOne(Wrappers.<ProjectInferenceOverride>lambdaQuery()
                .eq(ProjectInferenceOverride::getProjectName, project)
                .eq(ProjectInferenceOverride::getKind, kind));
    }

    /** chat 覆盖目标必须是场景别名：非保留、kind=chat、已绑可用模型；vision 键额外要求可看图。 */
    private String requireScenarioTarget(String alias, String rawTarget, boolean requiresVision) {
        String target = SystemModelAliases.normalize(rawTarget);
        if (SystemModelAliases.isReserved(target)) {
            throw new VastCortexBadRequestException(
                    "override target must be a scenario alias, not reserved: " + target);
        }
        SystemModel row = systemModelMapper.selectById(target);
        if (row == null || row.getKind() != SystemModelKind.CHAT) {
            throw new VastCortexBadRequestException(
                    "override target must be a chat scenario alias: " + target);
        }
        Optional<ModelConfig> model = systemModelService.assigned(target);
        if (model.isEmpty()) {
            throw new VastCortexBadRequestException(
                    "override target has no usable model: " + target);
        }
        if (requiresVision && !model.get().isVision()) {
            throw new VastCortexBadRequestException(
                    alias + " override target must be vision-capable: " + target);
        }
        return target;
    }

    /** inference 覆盖目标必须是目录中存在、enabled 且类型与 kind 一致的模型。 */
    private ModelConfig requireInferenceModel(String kind, String rawModelId) {
        String modelId = rawModelId.trim();
        Optional<ModelConfig> model = systemModelService.usableCatalogModel(modelId);
        if (model.isEmpty()) {
            throw new VastCortexBadRequestException(
                    "override model not found or disabled: " + modelId);
        }
        SystemModelKind required = SystemModelKind.fromValue(kind);
        if (model.get().getModelType() != required.requiredModelType()) {
            throw new VastCortexBadRequestException(
                    "override model type mismatch for " + kind + ": " + modelId);
        }
        return model.get();
    }

    /** 覆盖视图组装：chat 用 assigned(target) 判可用，inference 用 usableCatalogModel 判可用并取名称。 */
    private final class Builder {

        private final String project;
        private OverrideCell defaultTarget;
        private OverrideCell visionTarget;
        private OverrideCell embeddingModel;
        private OverrideCell rerankModel;
        private OverrideCell ocrModel;

        private Builder(String project) {
            this.project = project;
        }

        private void chat(String alias, String targetAlias) {
            Optional<ModelConfig> model = systemModelService.assigned(targetAlias);
            boolean usable = model.isPresent();
            if (usable && SystemModelAliases.VISION.equals(alias)) {
                // vision 键的目标必须可看图：写入校验过后模型可能被换/丢看图能力，矩阵要标红
                usable = model.get().isVision();
            }
            OverrideCell override = new OverrideCell(targetAlias, targetAlias, usable);
            if (SystemModelAliases.DEFAULT.equals(alias)) {
                defaultTarget = override;
            } else if (SystemModelAliases.VISION.equals(alias)) {
                visionTarget = override;
            }
        }

        private void inference(String kind, String modelId) {
            Optional<ModelConfig> model = systemModelService.usableCatalogModel(modelId);
            String label = model.map(ModelConfig::getName).orElse(null);
            OverrideCell override = new OverrideCell(modelId, label, model.isPresent());
            if (SystemModelAliases.EMBEDDING.equals(kind)) {
                embeddingModel = override;
            } else if (SystemModelAliases.RERANK.equals(kind)) {
                rerankModel = override;
            } else if (SystemModelAliases.OCR.equals(kind)) {
                ocrModel = override;
            }
        }

        private ProjectModelOverrides build() {
            return new ProjectModelOverrides(
                    project, defaultTarget, visionTarget, embeddingModel, rerankModel, ocrModel);
        }
    }
}
