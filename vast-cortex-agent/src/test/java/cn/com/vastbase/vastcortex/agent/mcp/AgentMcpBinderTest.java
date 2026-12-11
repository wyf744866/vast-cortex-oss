package cn.com.vastbase.vastcortex.agent.mcp;

import cn.com.vastbase.vastcortex.agent.config.HarnessSharedRuntime;
import cn.com.vastbase.vastcortex.agent.definition.entity.AgentDefinition;
import cn.com.vastbase.vastcortex.agent.definition.mapper.AgentDefinitionMapper;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.mcp.client.McpConnectionPlan;
import cn.com.vastbase.vastcortex.mcp.event.RemoteMcpChangedEvent;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.service.RemoteMcpService;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.core.tool.mcp.McpClientWrapper;
import io.agentscope.core.tool.mcp.McpTool;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentMcpBinderTest {

    @Test
    void ensureIsIdempotentAndRemoveDropsRegistration() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        stubListTools(wrapper);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setName("db-sandbox");
        endpoint.setEndpoint("http://127.0.0.1:9/mcp");
        endpoint.setProtocol("http");
        endpoint.setTimeout(15);
        when(remoteMcpService.requireEnabledByName("db-sandbox")).thenReturn(endpoint);

        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                assertEquals("db-sandbox", name);
                assertEquals("http", plan.protocol());
                return wrapper;
            }
        };

        binder.ensure(List.of("db-sandbox"));
        binder.ensure(List.of("db-sandbox"));
        verify(wrapper, times(1)).initialize();
        verify(toolkit, never()).registerMcpClient(any());
        verify(remoteMcpService, times(1)).requireEnabledByName("db-sandbox");

        binder.invalidate("db-sandbox");
        verify(wrapper).close();
        verify(toolkit).removeMcpClient("db-sandbox");
        assertEquals(List.of(), binder.registeredNames());

        verify(remoteMcpService, never()).get(any());
    }

    @Test
    void springUsesSharedRuntimeConstructor() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentDefinitionMapper definitionMapper = mock(AgentDefinitionMapper.class);
        when(definitionMapper.selectList(isNull())).thenReturn(List.of());

        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.registerBean(RemoteMcpService.class, () -> remoteMcpService);
            context.registerBean(HarnessSharedRuntime.class, () -> sharedRuntime);
            context.registerBean(AgentDefinitionMapper.class, () -> definitionMapper);
            context.register(AgentMcpBinder.class);
            context.refresh();

            assertNotNull(context.getBean(AgentMcpBinder.class));
            verify(sharedRuntime).toolkit();
            verify(definitionMapper).selectList(isNull());
        }
    }

    @Test
    void loadedSelectionDropsClientWhenDefinitionRemovesMcp() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        stubListTools(wrapper);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-mcp")).thenReturn(enabledEndpoint("db-mcp"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentDefinitionMapper definitionMapper = mock(AgentDefinitionMapper.class);
        when(definitionMapper.selectList(isNull())).thenReturn(List.of(definition("talk", List.of("db-mcp"))));
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime, definitionMapper) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                return wrapper;
            }
        };

        binder.loadDefinitionSelections();
        binder.ensure(List.of("db-mcp"));
        binder.syncDefinition("talk", List.of());

        verify(wrapper).close();
        assertEquals(List.of(), binder.registeredNames());
    }

    @Test
    void loadedSelectionKeepsClientStillUsedByAnotherDefinition() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        stubListTools(wrapper);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-mcp")).thenReturn(enabledEndpoint("db-mcp"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentDefinitionMapper definitionMapper = mock(AgentDefinitionMapper.class);
        when(definitionMapper.selectList(isNull())).thenReturn(List.of(
                definition("talk", List.of("db-mcp")),
                definition("other", List.of("db-mcp"))));
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime, definitionMapper) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                return wrapper;
            }
        };

        binder.loadDefinitionSelections();
        binder.ensure(List.of("db-mcp"));
        binder.syncDefinition("talk", List.of());

        verify(wrapper, never()).close();
        assertEquals(List.of("db-mcp"), binder.registeredNames());
    }

    @Test
    void planFingerprintIgnoresOpenedClientIdentity() {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setEndpoint("http://127.0.0.1:9/mcp");
        endpoint.setProtocol("http");
        McpConnectionPlan first = cn.com.vastbase.vastcortex.mcp.client.McpTransportFactory.plan(
                endpoint, Duration.ofSeconds(15));
        McpConnectionPlan second = cn.com.vastbase.vastcortex.mcp.client.McpTransportFactory.plan(
                endpoint, Duration.ofSeconds(15));
        assertEquals(first.fingerprint(), second.fingerprint());
    }

    @Test
    void failedRegisterBacksOffUntilInvalidate() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        stubListTools(wrapper);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        RemoteMcpEndpoint endpoint = enabledEndpoint("db-sandbox");
        when(remoteMcpService.requireEnabledByName("db-sandbox")).thenReturn(endpoint);
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AtomicInteger opens = new AtomicInteger();
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                if (opens.incrementAndGet() == 1) {
                    throw new IllegalStateException("connect failed");
                }
                return wrapper;
            }
        };

        binder.ensure(List.of("db-sandbox"));
        binder.ensure(List.of("db-sandbox"));
        assertEquals(1, opens.get());
        assertEquals(List.of(), binder.registeredNames());

        binder.invalidate("db-sandbox");
        binder.ensure(List.of("db-sandbox"));

        verify(wrapper, times(1)).initialize();
        assertEquals(List.of("db-sandbox"), binder.registeredNames());
    }

    @Test
    void syncDefinitionReturnsWhileConnectStillRunning() throws Exception {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-sandbox")).thenReturn(enabledEndpoint("db-sandbox"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                entered.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                throw new IllegalStateException("connect failed");
            }
        };

        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<?> call = caller.submit(() -> binder.syncDefinition("agent-1", List.of("db-sandbox")));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            call.get(500, TimeUnit.MILLISECONDS);
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }

    @Test
    void ensureStopsWaitingWhenConnectExceedsRequestBudget() throws Exception {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-sandbox")).thenReturn(enabledEndpoint("db-sandbox"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger opens = new AtomicInteger();
        AgentMcpBinder binder = new AgentMcpBinder(
                remoteMcpService,
                sharedRuntime,
                Duration.ofMillis(200),
                Duration.ofMinutes(5)) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                opens.incrementAndGet();
                entered.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                throw new IllegalStateException("connect failed");
            }
        };

        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = caller.submit(() -> binder.ensure(List.of("db-sandbox")));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            long started = System.nanoTime();
            first.get(2, TimeUnit.SECONDS);
            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            assertTrue(elapsedMs < 1500, "elapsedMs=" + elapsedMs);

            long secondStarted = System.nanoTime();
            binder.ensure(List.of("db-sandbox"));
            long secondElapsedMs = (System.nanoTime() - secondStarted) / 1_000_000L;
            assertTrue(secondElapsedMs < 500, "secondElapsedMs=" + secondElapsedMs);
            assertEquals(1, opens.get());
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }

    @Test
    void renameEventDropsPreviousClient() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime);

        binder.onRemoteMcpChanged(new RemoteMcpChangedEvent(this, "id-1", "db", "db2"));

        verify(toolkit).removeMcpClient("db");
        verify(toolkit).removeMcpClient("db2");
    }

    @Test
    void ensureRegistersMultipleServers() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        stubListTools(wrapper);
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-a")).thenReturn(enabledEndpoint("db-a"));
        when(remoteMcpService.requireEnabledByName("db-b")).thenReturn(enabledEndpoint("db-b"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);

        AtomicInteger openCalls = new AtomicInteger();
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                openCalls.incrementAndGet();
                return wrapper;
            }
        };

        binder.ensure(List.of("db-a", "db-b"));

        assertEquals(2, openCalls.get());
        verify(wrapper, times(2)).initialize();
        verify(toolkit, never()).registerMcpClient(any());
        assertEquals(2, binder.registeredNames().size());
    }

    @Test
    void ensureRegistersToolsFromMapInputSchema() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        McpSchema.Tool tool = mock(McpSchema.Tool.class);
        when(tool.name()).thenReturn("execute_sql");
        when(tool.description()).thenReturn("沙箱sql执行");
        when(tool.inputSchema()).thenReturn(Map.of(
                "type", "object",
                "properties", Map.of("sql", Map.of("type", "string"))));
        when(tool.outputSchema()).thenReturn(null);
        when(tool.annotations()).thenReturn(null);
        when(wrapper.initialize()).thenReturn(Mono.empty());
        when(wrapper.listTools()).thenReturn(Mono.just(List.of(tool)));
        when(toolkit.removeMcpClient(any())).thenReturn(Mono.empty());
        when(remoteMcpService.requireEnabledByName("db-mcp")).thenReturn(enabledEndpoint("db-mcp"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                return wrapper;
            }
        };

        binder.ensure(List.of("db-mcp"));

        ArgumentCaptor<AgentTool> registered = ArgumentCaptor.forClass(AgentTool.class);
        verify(toolkit).registerAgentTool(registered.capture());
        verify(toolkit, never()).registerMcpClient(any());
        assertEquals("execute_sql", registered.getValue().getName());

        binder.invalidate("db-mcp");
        verify(toolkit).removeTool("execute_sql");
        verify(wrapper).close();
    }

    @Test
    void ensureSwallowsLinkageErrorAndClosesClient() {
        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        Toolkit toolkit = mock(Toolkit.class);
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        when(wrapper.initialize()).thenReturn(Mono.error(new NoSuchMethodError("inputSchema")));
        when(remoteMcpService.requireEnabledByName("db-mcp")).thenReturn(enabledEndpoint("db-mcp"));
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(toolkit);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime) {
            @Override
            McpClientWrapper openClient(McpConnectionPlan plan, String name) {
                return wrapper;
            }
        };

        binder.ensure(List.of("db-mcp"));

        assertEquals(List.of(), binder.registeredNames());
        verify(wrapper).close();
        verify(toolkit, never()).registerMcpClient(any());
    }

    @Test
    void syncShellRestoresMcpToolsRemovedFromShellCopy() {
        Toolkit shared = new Toolkit();
        McpClientWrapper wrapper = mock(McpClientWrapper.class);
        when(wrapper.getName()).thenReturn("db-mcp");
        McpTool executeSql = new McpTool(
                "execute_sql", "run", Map.of("type", "object"), null, wrapper, null, "db-mcp", false);
        shared.registerAgentTool(executeSql);
        Toolkit shell = new Toolkit();
        McpClientWrapper staleWrapper = mock(McpClientWrapper.class);
        when(staleWrapper.getName()).thenReturn("gone");
        shell.registerAgentTool(new McpTool(
                "old_tool", "", Map.of("type", "object"), null, staleWrapper, null, "gone", false));

        RemoteMcpService remoteMcpService = mock(RemoteMcpService.class);
        HarnessSharedRuntime sharedRuntime = mock(HarnessSharedRuntime.class);
        when(sharedRuntime.toolkit()).thenReturn(shared);
        AgentMcpBinder binder = new AgentMcpBinder(remoteMcpService, sharedRuntime);

        binder.syncShell(shell);

        assertEquals(executeSql, shell.getTool("execute_sql"));
        assertNull(shell.getTool("old_tool"));
    }

    private static AgentDefinition definition(String agentId, List<String> mcps) {
        AgentDefinition row = new AgentDefinition();
        row.setId(agentId);
        row.setConfigJson(AgentDefinitionConfig.of("", "", false, List.of(), mcps));
        return row;
    }

    private static void stubListTools(McpClientWrapper wrapper) {
        when(wrapper.initialize()).thenReturn(Mono.empty());
        when(wrapper.listTools()).thenReturn(Mono.just(List.of()));
    }

    private static RemoteMcpEndpoint enabledEndpoint(String name) {
        RemoteMcpEndpoint endpoint = new RemoteMcpEndpoint();
        endpoint.setName(name);
        endpoint.setEndpoint("http://127.0.0.1:9/mcp");
        endpoint.setProtocol("http");
        endpoint.setTimeout(15);
        return endpoint;
    }
}
