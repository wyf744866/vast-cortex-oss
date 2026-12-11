package cn.com.vastbase.vastcortex.mcp.service.impl;

import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.entity.RemoteMcpEndpointRecord;
import cn.com.vastbase.vastcortex.mcp.mapper.McpProjectMapper;
import cn.com.vastbase.vastcortex.mcp.mapper.RemoteMcpEndpointMapper;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.client.McpClient;
import cn.com.vastbase.vastcortex.mcp.probe.RemoteMcpProbeService;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * get(id) 在同一 config revision 下只查库一次。
 */
class RemoteMcpServiceImplGetCacheTest {

    private RemoteMcpEndpointMapper mapper;
    private ConfigRevisionService revisionService;
    private RemoteMcpServiceImpl service;

    @BeforeEach
    void setUp() {
        mapper = mock(RemoteMcpEndpointMapper.class);
        revisionService = mock(ConfigRevisionService.class);
        when(revisionService.current()).thenReturn(1L);
        service = new RemoteMcpServiceImpl(
                mapper,
                mock(McpProjectMapper.class),
                LlmCryptoService.withKey("AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="),
                revisionService,
                mock(RemoteMcpProbeService.class),
                mock(McpClient.class),
                mock(org.springframework.context.ApplicationEventPublisher.class));
    }

    @Test
    void getHitsCacheWithinSameRevision() {
        RemoteMcpEndpointRecord row = new RemoteMcpEndpointRecord();
        row.setId("ep1");
        row.setName("n");
        row.setEndpoint("http://127.0.0.1/mcp");
        row.setProtocol(McpDefaults.PROTOCOL_HTTP);
        row.setStatus(McpDefaults.STATUS_ENABLED);
        row.setTimeout(5);
        row.setCreatedAt(Instant.now());
        row.setUpdatedAt(Instant.now());
        when(mapper.selectById("ep1")).thenReturn(row);

        RemoteMcpEndpoint first = service.get("ep1");
        RemoteMcpEndpoint second = service.get("ep1");
        assertEquals("ep1", first.getId());
        assertSame(first, second);
        verify(mapper, times(1)).selectById("ep1");
    }

    @Test
    void getReloadsAfterRevisionBump() {
        RemoteMcpEndpointRecord row = new RemoteMcpEndpointRecord();
        row.setId("ep1");
        row.setName("n");
        row.setEndpoint("http://127.0.0.1/mcp");
        row.setProtocol(McpDefaults.PROTOCOL_HTTP);
        row.setStatus(McpDefaults.STATUS_ENABLED);
        row.setTimeout(5);
        row.setCreatedAt(Instant.now());
        row.setUpdatedAt(Instant.now());
        when(mapper.selectById("ep1")).thenReturn(row);
        when(revisionService.current()).thenReturn(1L, 1L, 2L, 2L);

        service.get("ep1");
        service.get("ep1");
        service.get("ep1");
        verify(mapper, times(2)).selectById("ep1");
    }
}
