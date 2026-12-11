package cn.com.vastbase.vastcortex.mcp.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.entity.McpProject;
import cn.com.vastbase.vastcortex.mcp.entity.RemoteMcpEndpointRecord;
import cn.com.vastbase.vastcortex.mcp.mapper.McpProjectMapper;
import cn.com.vastbase.vastcortex.mcp.mapper.RemoteMcpEndpointMapper;
import cn.com.vastbase.vastcortex.mcp.probe.RemoteMcpProbeService;
import cn.com.vastbase.vastcortex.mcp.service.impl.RemoteMcpServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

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
class RemoteMcpServiceAnnotationTest {

    @Mock
    private RemoteMcpEndpointMapper mapper;
    @Mock
    private McpProjectMapper projectMapper;
    @Mock
    private LlmCryptoService crypto;
    @Mock
    private ConfigRevisionService configRevisionService;
    @Mock
    private RemoteMcpProbeService probeService;
    @InjectMocks
    private RemoteMcpServiceImpl service;

    @Test
    void saveProjectsWritesAndIncrementsRevision() {
        when(mapper.selectById("mcp-1")).thenReturn(new RemoteMcpEndpointRecord());
        when(projectMapper.projectExists("ai-ops")).thenReturn(1);

        service.saveProjects("mcp-1", List.of("ai-ops"));

        // 覆盖式替换 = 先清空再写入
        verify(projectMapper).delete(any());
        verify(projectMapper).insert(argThat((McpProject p) ->
                "mcp-1".equals(p.getMcpId()) && "ai-ops".equals(p.getProjectName())));
        verify(configRevisionService).increment();
    }

    @Test
    void saveProjectsRejectsUnknownProject() {
        when(mapper.selectById("mcp-1")).thenReturn(new RemoteMcpEndpointRecord());
        when(projectMapper.projectExists("ghost")).thenReturn(0);

        assertThrows(VastCortexBadRequestException.class,
                () -> service.saveProjects("mcp-1", List.of("ghost")));
        verify(projectMapper, never()).insert(any(McpProject.class));
        verify(projectMapper, never()).delete(any());
    }
}
