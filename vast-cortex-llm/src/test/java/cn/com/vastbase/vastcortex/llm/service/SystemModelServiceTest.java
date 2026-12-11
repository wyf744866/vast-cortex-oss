package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.event.SystemEmbeddingAssignmentChangedEvent;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.mapper.SystemModelMapper;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;
import cn.com.vastbase.vastcortex.llm.service.ModelConfigService;
import cn.com.vastbase.vastcortex.llm.entity.ProjectChatOverride;
import cn.com.vastbase.vastcortex.llm.entity.ProjectInferenceOverride;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectChatOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectInferenceOverrideMapper;
import cn.com.vastbase.vastcortex.llm.service.impl.SystemModelServiceImpl;
import cn.com.vastbase.vastcortex.llm.support.ModelConnectionResolver;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SystemModelServiceTest {

    @Test
    void vendorModelNameIsRejectedByNaming() {
        assertThrows(VastCortexBadRequestException.class, () -> SystemModelAliases.normalize("GPT-4o"));
        assertThrows(VastCortexBadRequestException.class, () -> SystemModelAliases.normalize("qwen2.5-72b"));
    }

    @Test
    void unregisteredAliasIsRejectedByGateway() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        SystemModelService service = service(repository, mock(ModelConfigService.class));

        assertThrows(VastCortexBadRequestException.class, () -> service.gatewayChain("deepseek-v4-flash"));
    }

    @Test
    void visionRequiresVisionCapableModel() {
        ModelConfigService models = mock(ModelConfigService.class);
        when(models.findById("m1")).thenReturn(Optional.of(chat("m1", false)));
        SystemModelService service = service(mock(SystemModelMapper.class), models);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.assign(spec(SystemModelAliases.VISION, null, null, "m1")));
    }

    @Test
    void reservedVisionKeepsVisionRequirementEvenIfRequestSaysOtherwise() {
        SystemModelSpec spec = spec(SystemModelAliases.VISION, SystemModelKind.CHAT, Boolean.FALSE, "m1");

        assertTrue(spec.isRequiresVision());
        assertEquals(SystemModelKind.CHAT, spec.getKind());
    }

    @Test
    void unassignedReservedChatAliasHasEmptyGatewayChain() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        SystemModelService service = service(repository, mock(ModelConfigService.class));

        assertTrue(service.gatewayChain("vision").isEmpty());
    }

    @Test
    void defaultAssignmentBumpsRevision() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ConfigRevisionService revision = mock(ConfigRevisionService.class);
        when(models.findById("m1")).thenReturn(Optional.of(chat("m1", false)));
        SystemModelService service = service(repository, models, revision);

        service.assign(spec(SystemModelAliases.DEFAULT, null, null, "m1"));

        verify(revision).increment();
    }

    @Test
    void customChatAliasIsForwardedByGateway() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        SystemModel row = new SystemModel(
                "fast", SystemModelKind.CHAT, false, "意图识别用的小模型", "m1", List.of());
        when(repository.selectById("fast")).thenReturn(row);
        when(models.findById("m1")).thenReturn(Optional.of(chat("m1", false)));
        SystemModelService service = service(repository, models);

        List<ModelConfig> chain = service.gatewayChain("fast");

        assertEquals(1, chain.size());
        assertEquals("m1", chain.get(0).getId());
    }

    @Test
    void customAliasCannotTakeAnInferenceKind() {
        assertThrows(VastCortexBadRequestException.class,
                () -> spec("my-embedding", SystemModelKind.EMBEDDING, null, "m1"));
    }

    @Test
    void createRejectsExistingAlias() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        when(repository.selectById("fast")).thenReturn(new SystemModel(
                "fast", SystemModelKind.CHAT, false, null, "m1", List.of()));
        SystemModelService service = service(repository, mock(ModelConfigService.class));

        assertThrows(VastCortexConflictException.class,
                () -> service.create(spec("fast", SystemModelKind.CHAT, null, null)));
    }

    @Test
    void createRejectsReservedAlias() {
        SystemModelService service = service(mock(SystemModelMapper.class), mock(ModelConfigService.class));
        assertThrows(VastCortexBadRequestException.class,
                () -> service.create(spec(SystemModelAliases.DEFAULT, null, null, null)));
    }

    @Test
    void gatewayChainUsesReservedVisionRequirementEvenIfRowIsDirty() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        // DB 行被写成 requires_vision=false，读路径仍必须按保留定义要求看图
        SystemModel dirty = new SystemModel(
                SystemModelAliases.VISION, SystemModelKind.CHAT, false, null, "m1", List.of());
        when(repository.selectById(SystemModelAliases.VISION)).thenReturn(dirty);
        when(models.findById("m1")).thenReturn(Optional.of(chat("m1", false)));
        SystemModelService service = service(repository, models);

        assertTrue(service.gatewayChain(SystemModelAliases.VISION).isEmpty());
    }

    @Test
    void customAliasesAppearInAliasList() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        when(repository.selectList(any())).thenReturn(List.of(
                new SystemModel(
                        SystemModelAliases.DEFAULT, SystemModelKind.CHAT, false, null, "m1", List.of()),
                new SystemModel(
                        "fast", SystemModelKind.CHAT, false, null, "m2", List.of())));
        when(models.findByIds(any())).thenReturn(List.of(chat("m1", false), chat("m2", false)));
        SystemModelService service = service(repository, models);

        assertEquals(List.of("default", "fast"), service.aliases());
    }

    @Test
    void listPlacesUnconfiguredReservedAliasesAsPlaceholders() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        when(repository.selectList(any())).thenReturn(List.of());
        SystemModelService service = service(repository, mock(ModelConfigService.class));

        List<SystemModel> rows = service.list();

        assertEquals(SystemModelAliases.all().size(), rows.size());
        assertEquals(SystemModelAliases.DEFAULT, rows.get(0).getAlias());
        assertTrue(rows.get(0).getModelId() == null);
    }

    @Test
    void releaseModelBumpsRevision() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ConfigRevisionService revision = mock(ConfigRevisionService.class);
        // 一行指向 m1（清空）、一行的 fallbacks 引用 m2（保留不动）
        when(repository.selectList(any())).thenReturn(List.of(
                new SystemModel(SystemModelAliases.DEFAULT, SystemModelKind.CHAT, false, null, "m1", List.of()),
                new SystemModel("fast", SystemModelKind.CHAT, false, null, "m2", List.of("m1", "m2"))));
        SystemModelService service = service(repository, mock(ModelConfigService.class), revision);

        service.releaseModel("m1");

        verify(repository).clearModel(SystemModelAliases.DEFAULT, List.of());
        verify(repository).replaceFallbacks("fast", List.of("m2"));
        verify(revision).increment();
    }

    @Test
    void disabledAssignmentIsNotAnAlias() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        SystemModel row = new SystemModel(
                SystemModelAliases.DEFAULT, SystemModelKind.CHAT, false, null, "m1", List.of());
        when(repository.selectList(any())).thenReturn(List.of(row));
        when(repository.selectById(SystemModelAliases.DEFAULT)).thenReturn(row);
        ModelConfig disabled = chat("m1", false);
        disabled.setEnabled(false);
        when(models.findByIds(any())).thenReturn(List.of(disabled));
        when(models.findById("m1")).thenReturn(Optional.of(disabled));
        SystemModelService service = service(repository, models);

        assertTrue(service.aliases().isEmpty());
        assertTrue(service.assigned(SystemModelAliases.DEFAULT).isEmpty());
    }

    @Test
    void embeddingReassignmentPublishesChangeEvent() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ConfigRevisionService revision = mock(ConfigRevisionService.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        when(repository.selectById(SystemModelAliases.EMBEDDING)).thenReturn(
                new SystemModel(
                        SystemModelAliases.EMBEDDING,
                        SystemModelKind.EMBEDDING,
                        false,
                        null,
                        "e1",
                        List.of()));
        when(models.findById("e2")).thenReturn(Optional.of(embedding("e2")));
        ModelConnectionResolver resolver = mock(ModelConnectionResolver.class);
        when(resolver.attach(any())).thenAnswer(invocation -> invocation.getArgument(0));
        SystemModelService service = new SystemModelServiceImpl(
                repository, mock(ProjectChatOverrideMapper.class), mock(ProjectInferenceOverrideMapper.class), models, revision, resolver, publisher);

        service.assign(spec(SystemModelAliases.EMBEDDING, SystemModelKind.EMBEDDING, null, "e2"));

        verify(publisher).publishEvent(isA(SystemEmbeddingAssignmentChangedEvent.class));
    }

    private static SystemModelSpec spec(String alias, SystemModelKind kind, Boolean requiresVision, String modelId) {
        return SystemModelSpec.of(alias, kind, requiresVision, null, modelId, List.of());
    }

    private static SystemModelService service(SystemModelMapper repository, ModelConfigService models) {
        return service(repository, models, mock(ConfigRevisionService.class));
    }

    private static SystemModelService service(SystemModelMapper repository,
                                              ModelConfigService models,
                                              ConfigRevisionService revision) {
        ModelConnectionResolver resolver = mock(ModelConnectionResolver.class);
        when(resolver.attach(any())).thenAnswer(invocation -> invocation.getArgument(0));
        return new SystemModelServiceImpl(
                repository, mock(ProjectChatOverrideMapper.class), mock(ProjectInferenceOverrideMapper.class),
                models, revision, resolver, mock(ApplicationEventPublisher.class));
    }

    private static ModelConfig chat(String id, boolean vision) {
        ModelConfig config = new ModelConfig();
        config.setId(id);
        config.setModelType(ModelType.CHAT);
        config.setEnabled(true);
        config.setVision(vision);
        return config;
    }

    private static ModelConfig embedding(String id) {
        ModelConfig config = new ModelConfig();
        config.setId(id);
        config.setModelType(ModelType.EMBEDDING);
        config.setEnabled(true);
        return config;
    }
    // ── 模型按项目覆盖：网关链与 inference 解析 ──

    @Test
    void gatewayChainUsesProjectOverrideForDefault() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectChatOverrideMapper overrides = mock(ProjectChatOverrideMapper.class);
        when(repository.selectById("fast")).thenReturn(
                new SystemModel(
                        "fast", SystemModelKind.CHAT, false, null, "m-fast", List.of("m-fb")));
        when(models.findById("m-fast")).thenReturn(Optional.of(chat("m-fast", false)));
        when(models.findById("m-fb")).thenReturn(Optional.of(chat("m-fb", false)));
        when(overrides.selectOne(any())).thenReturn(new ProjectChatOverride("ai-ops", "default", "fast"));

        SystemModelService service = service(repository, models, overrides);
        List<String> chain = new ArrayList<>();
        for (ModelConfig config : service.gatewayChain("default", "ai-ops")) {
            chain.add(config.getId());
        }
        assertEquals(List.of("m-fast", "m-fb"), chain);
    }

    @Test
    void gatewayChainWithoutOverrideUsesGlobalDefault() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        when(repository.selectById("default")).thenReturn(
                new SystemModel(
                        "default", SystemModelKind.CHAT, false, null, "m-global", List.of()));
        when(models.findById("m-global")).thenReturn(Optional.of(chat("m-global", false)));

        SystemModelService service = service(repository, models);
        assertEquals(1, service.gatewayChain("default", "ai-ops").size());
    }

    @Test
    void gatewayChainOverrideTargetUnusableYieldsEmptyNotGlobal() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectChatOverrideMapper overrides = mock(ProjectChatOverrideMapper.class);
        when(repository.selectById("default")).thenReturn(
                new SystemModel(
                        "default", SystemModelKind.CHAT, false, null, "m-global", List.of()));
        when(models.findById("m-global")).thenReturn(Optional.of(chat("m-global", false)));
        when(repository.selectById("fast")).thenReturn(
                new SystemModel(
                        "fast", SystemModelKind.CHAT, false, null, null, List.of()));
        when(overrides.selectOne(any())).thenReturn(new ProjectChatOverride("ai-ops", "default", "fast"));

        SystemModelService service = service(repository, models, overrides);
        // 覆盖目标未绑模型：链为空即别名不可用，不得回退全局 default
        assertTrue(service.gatewayChain("default", "ai-ops").isEmpty());
    }

    @Test
    void gatewayChainVisionOverrideFiltersNonVisionModels() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectChatOverrideMapper overrides = mock(ProjectChatOverrideMapper.class);
        when(repository.selectById("vl")).thenReturn(
                new SystemModel(
                        "vl", SystemModelKind.CHAT, false, null, "m9", List.of()));
        // 目标场景本身可用，但模型不可看图（写入后被换掉）
        when(models.findById("m9")).thenReturn(Optional.of(chat("m9", false)));
        when(overrides.selectOne(any())).thenReturn(new ProjectChatOverride("ai-ops", "vision", "vl"));

        SystemModelService service = service(repository, models, overrides);
        // vision 键：链按可看图过滤后为空，按别名不可用处理，不派发不可看图模型
        assertTrue(service.gatewayChain("vision", "ai-ops").isEmpty());
    }

    @Test
    void gatewayChainOverrideTargetDeletedThrowsNotGlobal() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectChatOverrideMapper overrides = mock(ProjectChatOverrideMapper.class);
        when(repository.selectById("default")).thenReturn(
                new SystemModel(
                        "default", SystemModelKind.CHAT, false, null, "m-global", List.of()));
        when(models.findById("m-global")).thenReturn(Optional.of(chat("m-global", false)));
        // 场景行已被删除，覆盖行留存（target_alias 无外键级联）：按 unknown alias 报错，不回退全局
        when(overrides.selectOne(any())).thenReturn(new ProjectChatOverride("ai-ops", "default", "fast"));

        SystemModelService service = service(repository, models, overrides);
        assertThrows(VastCortexBadRequestException.class,
                () -> service.gatewayChain("default", "ai-ops"));
    }

    @Test
    void gatewayChainScenarioCallIgnoresProjectOverride() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectChatOverrideMapper overrides = mock(ProjectChatOverrideMapper.class);
        when(repository.selectById("fast")).thenReturn(
                new SystemModel(
                        "fast", SystemModelKind.CHAT, false, null, "m-fast", List.of()));
        when(models.findById("m-fast")).thenReturn(Optional.of(chat("m-fast", false)));
        when(overrides.selectOne(any())).thenReturn(new ProjectChatOverride("ai-ops", "default", "other"));

        SystemModelService service = service(repository, models, overrides);
        assertEquals(1, service.gatewayChain("fast", "ai-ops").size());
    }

    @Test
    void assignedForProjectUsesInferenceOverride() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectInferenceOverrideMapper inferenceOverrides = mock(ProjectInferenceOverrideMapper.class);
        when(repository.selectById(SystemModelAliases.EMBEDDING)).thenReturn(
                new SystemModel(
                        SystemModelAliases.EMBEDDING, SystemModelKind.EMBEDDING, false, null, "e1", List.of()));
        when(models.findById("e1")).thenReturn(Optional.of(embedding("e1")));
        when(models.findById("e2")).thenReturn(Optional.of(embedding("e2")));
        when(inferenceOverrides.selectOne(any())).thenReturn(
                new ProjectInferenceOverride("ai-ops", "embedding", "e2"));

        SystemModelService service = service(repository, models, inferenceOverrides);
        assertEquals("e2", service.assignedForProject("embedding", "ai-ops").orElseThrow().getId());
    }

    @Test
    void assignedForProjectUnusableOverrideIsEmptyNotDefault() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        ProjectInferenceOverrideMapper inferenceOverrides = mock(ProjectInferenceOverrideMapper.class);
        when(repository.selectById(SystemModelAliases.EMBEDDING)).thenReturn(
                new SystemModel(
                        SystemModelAliases.EMBEDDING, SystemModelKind.EMBEDDING, false, null, "e1", List.of()));
        when(models.findById("e1")).thenReturn(Optional.of(embedding("e1")));
        ModelConfig broken = embedding("e2");
        broken.setEnabled(false);
        when(models.findById("e2")).thenReturn(Optional.of(broken));
        when(inferenceOverrides.selectOne(any())).thenReturn(
                new ProjectInferenceOverride("ai-ops", "embedding", "e2"));

        SystemModelService service = service(repository, models, inferenceOverrides);
        // 覆盖失效返回空，不回退系统默认——embedding 与索引必须匹配
        assertTrue(service.assignedForProject("embedding", "ai-ops").isEmpty());
    }

    @Test
    void assignedForProjectWithoutOverrideUsesSystemDefault() {
        SystemModelMapper repository = mock(SystemModelMapper.class);
        ModelConfigService models = mock(ModelConfigService.class);
        when(repository.selectById(SystemModelAliases.EMBEDDING)).thenReturn(
                new SystemModel(
                        SystemModelAliases.EMBEDDING, SystemModelKind.EMBEDDING, false, null, "e1", List.of()));
        when(models.findById("e1")).thenReturn(Optional.of(embedding("e1")));

        SystemModelService service = service(repository, models);
        assertEquals("e1", service.assignedForProject("embedding", "ai-ops").orElseThrow().getId());
    }

    @Test
    void assignedForProjectRejectsChatAlias() {
        SystemModelService service = service(mock(SystemModelMapper.class), mock(ModelConfigService.class));
        assertThrows(VastCortexBadRequestException.class,
                () -> service.assignedForProject("default", "ai-ops"));
    }

    private static SystemModelService service(SystemModelMapper repository,
                                              ModelConfigService models,
                                              ProjectChatOverrideMapper chatOverrides) {
        return service(repository, models, chatOverrides, mock(ProjectInferenceOverrideMapper.class));
    }

    private static SystemModelService service(SystemModelMapper repository,
                                              ModelConfigService models,
                                              ProjectInferenceOverrideMapper inferenceOverrides) {
        return service(repository, models, mock(ProjectChatOverrideMapper.class), inferenceOverrides);
    }

    private static SystemModelService service(SystemModelMapper repository,
                                              ModelConfigService models,
                                              ProjectChatOverrideMapper chatOverrides,
                                              ProjectInferenceOverrideMapper inferenceOverrides) {
        ModelConnectionResolver resolver = mock(ModelConnectionResolver.class);
        when(resolver.attach(any())).thenAnswer(invocation -> invocation.getArgument(0));
        return new SystemModelServiceImpl(
                repository, chatOverrides, inferenceOverrides, models, mock(ConfigRevisionService.class),
                resolver, mock(ApplicationEventPublisher.class));
    }
}
