package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexNotFoundException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.entity.KnowledgeProject;
import cn.com.vastbase.vastcortex.rag.remote.entity.RemoteKnowledgeConnectionRecord;
import cn.com.vastbase.vastcortex.rag.remote.mapper.KnowledgeProjectMapper;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.probe.RemoteKnowledgeProbeService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeConnectionAccess;
import cn.com.vastbase.vastcortex.rag.remote.service.impl.RemoteKnowledgeServiceImpl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 项目关联：空 = 全项目下发；变更递增 revision。
 */
@ExtendWith(MockitoExtension.class)
class RemoteKnowledgeServiceAnnotationTest {

    @Mock
    private RemoteKnowledgeConnectionMapper mapper;
    @Mock
    private KnowledgeProjectMapper projectMapper;
    @Mock
    private LlmCryptoService crypto;
    @Mock
    private ConfigRevisionService configRevisionService;
    @Mock
    private RemoteKnowledgeProbeService probeService;
    @Mock
    private RemoteKnowledgeAdapterRegistry adapterRegistry;
    @Mock
    private RemoteKnowledgeConnectionAccess connectionAccess;
    @InjectMocks
    private RemoteKnowledgeServiceImpl service;

    @Test
    void saveProjectsWritesAndIncrementsRevision() {
        when(mapper.selectById("kb-1")).thenReturn(new RemoteKnowledgeConnectionRecord());
        when(projectMapper.projectExists("ai-ops")).thenReturn(1);

        service.saveProjects("kb-1", List.of("ai-ops"));

        // 覆盖式替换 = 先清空再写入
        verify(projectMapper).delete(any());
        verify(projectMapper).insert(argThat((KnowledgeProject row) ->
                "kb-1".equals(row.getKnowledgeId()) && "ai-ops".equals(row.getProjectName())));
        verify(configRevisionService).increment();
    }

    @Test
    void saveProjectsRejectsUnknownProject() {
        when(mapper.selectById("kb-1")).thenReturn(new RemoteKnowledgeConnectionRecord());
        when(projectMapper.projectExists("ghost")).thenReturn(0);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.saveProjects("kb-1", List.of("ghost")));
        verify(projectMapper, never()).insert(any(KnowledgeProject.class));
        verify(projectMapper, never()).delete(any());
    }

    @Test
    void saveProjectsRequiresExistingKnowledge() {
        when(mapper.selectById("kb-x")).thenReturn(null);

        assertThrows(VastCortexNotFoundException.class,
                () -> service.saveProjects("kb-x", List.of("ai-ops")));
    }

    @Test
    void listProjectsReadsAnnotation() {
        when(mapper.selectById("kb-1")).thenReturn(new RemoteKnowledgeConnectionRecord());
        when(projectMapper.selectList(any(LambdaQueryWrapper.class))).thenReturn(List.of(
                new KnowledgeProject("kb-1", "ai-ops")));

        assertEquals(List.of("ai-ops"), service.listProjects("kb-1"));
    }
}
