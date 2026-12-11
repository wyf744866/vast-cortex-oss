package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.entity.ProjectChatOverride;
import cn.com.vastbase.vastcortex.llm.entity.ProjectInferenceOverride;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectChatOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.ProjectInferenceOverrideMapper;
import cn.com.vastbase.vastcortex.llm.mapper.SystemModelMapper;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelKind;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrideWrite;
import cn.com.vastbase.vastcortex.llm.service.ProjectModelOverrideService.ProjectModelOverrides;
import cn.com.vastbase.vastcortex.llm.service.impl.ProjectModelOverrideServiceImpl;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectModelOverrideServiceTest {

    private static final String PROJECT = "ai-ops";

    @Mock
    private ProjectChatOverrideMapper chatMapper;
    @Mock
    private ProjectInferenceOverrideMapper inferenceMapper;
    @Mock
    private SystemModelMapper systemModelMapper;
    @Mock
    private SystemModelService systemModelService;
    @Mock
    private ConfigRevisionService configRevisionService;
    @InjectMocks
    private ProjectModelOverrideServiceImpl service;

    @BeforeEach
    void initTableInfo() {
        // mock mapper 不触发 MP 注册实体元数据；Service 内 LambdaUpdateWrapper.set() 立即解析列名，须显式初始化（幂等）
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProjectChatOverride.class);
        TableInfoHelper.initTableInfo(assistant, ProjectInferenceOverride.class);
    }

    @Test
    void saveRejectsUnknownProject() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(0);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write("fast", null, null, null, null)));
        verify(chatMapper, never()).insert(any(ProjectChatOverride.class));
    }

    @Test
    void chatOverrideWritesWithoutRevision() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        stubScenario("fast", "m1", false);

        service.save(PROJECT, write("fast", null, null, null, null));

        verify(chatMapper).insert(argThat((ProjectChatOverride row) ->
                PROJECT.equals(row.getProject()) && "default".equals(row.getAlias())
                        && "fast".equals(row.getTargetAlias())));
        // chat 覆盖不改拉取包内容，不递增 revision
        verify(configRevisionService, never()).increment();
    }

    @Test
    void chatOverrideRejectsReservedTarget() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write("vision", null, null, null, null)));
    }

    @Test
    void chatOverrideRejectsNonChatTarget() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        when(systemModelMapper.selectById("emb-scene")).thenReturn(
                new SystemModel(
                        "emb-scene", SystemModelKind.EMBEDDING, false, null, "e1", List.of()));

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write("emb-scene", null, null, null, null)));
    }

    @Test
    void chatOverrideRejectsTargetWithoutUsableModel() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        when(systemModelMapper.selectById("fast")).thenReturn(
                new SystemModel(
                        "fast", SystemModelKind.CHAT, false, null, "m1", List.of()));
        when(systemModelService.assigned("fast")).thenReturn(Optional.empty());

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write("fast", null, null, null, null)));
    }

    @Test
    void visionOverrideRequiresVisionCapableTarget() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        stubScenario("vl", "m9", false);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write(null, "vl", null, null, null)));
    }

    @Test
    void inferenceOverrideBumpsRevision() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        when(systemModelService.usableCatalogModel("e2"))
                .thenReturn(Optional.of(model("e2", ModelType.EMBEDDING)));

        service.save(PROJECT, write(null, null, "e2", null, null));

        verify(inferenceMapper).insert(argThat((ProjectInferenceOverride row) ->
                PROJECT.equals(row.getProject()) && "embedding".equals(row.getKind())
                        && "e2".equals(row.getModelId())));
        // inference 覆盖改变拉取包内容，必须递增 revision，否则端侧拿 204 传不到
        verify(configRevisionService).increment();
    }

    @Test
    void inferenceOverrideRejectsTypeMismatch() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        when(systemModelService.usableCatalogModel("c1"))
                .thenReturn(Optional.of(model("c1", ModelType.CHAT)));

        assertThrows(VastCortexBadRequestException.class,
                () -> service.save(PROJECT, write(null, null, "c1", null, null)));
        verify(configRevisionService, never()).increment();
    }

    @Test
    void clearingExistingInferenceOverridesBumpsRevision() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);
        when(inferenceMapper.selectOne(any())).thenReturn(
                new ProjectInferenceOverride(PROJECT, "embedding", "e1"));

        service.save(PROJECT, write(null, null, null, null, null));

        // 五键全 null：embedding/rerank/ocr 各删一次；仅 embedding 存在覆盖行，revision 递增
        verify(inferenceMapper, times(3)).delete(any());
        verify(configRevisionService).increment();
    }

    @Test
    void clearingAbsentInferenceOverridesDoesNotBumpRevision() {
        when(chatMapper.projectExists(PROJECT)).thenReturn(1);

        service.save(PROJECT, write(null, null, null, null, null));

        verify(inferenceMapper, times(3)).delete(any());
        verify(configRevisionService, never()).increment();
    }

    @Test
    void listByProjectBuildsUsableAndBrokenCells() {
        when(chatMapper.selectList(any())).thenReturn(List.of(
                new ProjectChatOverride(PROJECT, "default", "fast")));
        when(inferenceMapper.selectList(any())).thenReturn(List.of(
                new ProjectInferenceOverride(PROJECT, "embedding", "e2")));
        when(systemModelService.assigned("fast"))
                .thenReturn(Optional.of(model("m1", ModelType.CHAT)));
        // 真实 usableCatalogModel 会过滤禁用模型：失效覆盖表现为返回空
        when(systemModelService.usableCatalogModel("e2")).thenReturn(Optional.empty());

        ProjectModelOverrides row = service.listByProject(PROJECT);

        assertEquals(PROJECT, row.getProject());
        assertTrue(row.getDefaultTarget().isUsable());
        // 失效覆盖显式暴露（矩阵标红），而非隐藏或回退
        assertFalse(row.getEmbeddingModel().isUsable());
        assertEquals("e2", row.getEmbeddingModel().getValue());
    }

    @Test
    void visionCellMarkedUnusableWhenTargetLosesVisionCapability() {
        when(chatMapper.selectList(any())).thenReturn(List.of(
                new ProjectChatOverride(PROJECT, "default", "fast"),
                new ProjectChatOverride(PROJECT, "vision", "vl")));
        // 两个场景都可用（assigned 非空），但 vl 的模型不可看图——写入校验过后模型被换的场景
        when(systemModelService.assigned("fast"))
                .thenReturn(Optional.of(model("m1", ModelType.CHAT)));
        ModelConfig noVision = model("m9", ModelType.CHAT);
        when(systemModelService.assigned("vl")).thenReturn(Optional.of(noVision));

        ProjectModelOverrides row = service.listByProject(PROJECT);

        assertTrue(row.getDefaultTarget().isUsable());
        // vision 键必须补看图判定，否则矩阵不标红、vision 调用静默拿到不可看图模型
        assertFalse(row.getVisionTarget().isUsable());
    }

    private void stubScenario(String alias, String modelId, boolean vision) {
        when(systemModelMapper.selectById(alias)).thenReturn(
                new SystemModel(
                        alias, SystemModelKind.CHAT, false, null, modelId, List.of()));
        ModelConfig model = model(modelId, ModelType.CHAT);
        model.setVision(vision);
        when(systemModelService.assigned(alias)).thenReturn(Optional.of(model));
    }

    private static ProjectModelOverrideWrite write(String defaultTarget,
                                                   String visionTarget,
                                                   String embeddingModel,
                                                   String rerankModel,
                                                   String ocrModel) {
        return new ProjectModelOverrideWrite(
                defaultTarget, visionTarget, embeddingModel, rerankModel, ocrModel);
    }

    private static ModelConfig model(String id, ModelType type) {
        ModelConfig config = new ModelConfig();
        config.setId(id);
        config.setName(id);
        config.setModelType(type);
        config.setEnabled(true);
        return config;
    }
}
