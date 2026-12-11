package cn.com.vastbase.vastcortex.agent.protocol;

import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.agui.adapter.AguiAdapterConfig;
import io.agentscope.core.agui.event.AguiEvent;
import io.agentscope.core.agui.model.AguiMessage;
import io.agentscope.core.agui.model.RunAgentInput;
import io.agentscope.core.agui.processor.AgentResolver;
import io.agentscope.core.agui.processor.AguiRequestProcessor;
import io.agentscope.core.agui.runtime.AguiRuntimeContextRequest;
import io.agentscope.core.agui.runtime.AguiRuntimeContextResolver;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.agentprotocol.AgentFactory;
import io.agentscope.extensions.agentprotocol.AgentProtocolProperties;
import io.agentscope.extensions.agentprotocol.AgentProtocolTaskEventBus;
import io.agentscope.extensions.agentprotocol.AgentProtocolTaskStore;
import io.agentscope.extensions.agentprotocol.AgentRequest;
import io.agentscope.extensions.agentprotocol.RuntimeContextCustomizer;
import io.agentscope.extensions.agentprotocol.WorkspaceProtocolTaskRepository;
import io.agentscope.harness.agent.HarnessAgent;
import io.agentscope.harness.agent.IsolationScope;
import io.agentscope.harness.agent.filesystem.spec.LocalFilesystemSpec;
import io.agentscope.harness.agent.workspace.LocalFsMode;
import io.agentscope.harness.agent.workspace.WorkspaceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Flux;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 2.0.4 扩展点探针：会话级工作区隔离、AG-UI 处理器、Agent Protocol 任务仓。
 * openspec change: public-agent-protocols tasks 1.3–1.5。
 */
class AgentscopeProtocolExtensionProbeTest {

    private static final Duration WAIT_TIMEOUT = Duration.ofSeconds(15);

    @TempDir
    Path workspace;

    @Test
    void sessionIsolationKeepsWriteFileRootsSeparate() throws Exception {
        HarnessAgent agent = HarnessAgent.builder()
                .name("iso-probe")
                .sysPrompt("probe")
                .model(new StubModel("ok"))
                .toolkit(new Toolkit())
                .workspace(workspace)
                .filesystem(new LocalFilesystemSpec()
                        .mode(LocalFsMode.ROOTED)
                        .isolationScope(IsolationScope.SESSION))
                .disableToolsConfig()
                .disableShellTool()
                .enableSkillManageTool(false)
                .stateStore(new InMemoryAgentStateStore())
                .build();
        try {
            WorkspaceManager wm = agent.getWorkspaceManager();
            RuntimeContext sessionA = RuntimeContext.builder()
                    .userId("alice")
                    .sessionId("thread-a")
                    .build();
            RuntimeContext sessionB = RuntimeContext.builder()
                    .userId("bob")
                    .sessionId("thread-b")
                    .build();

            wm.writeUtf8WorkspaceRelative(sessionA, "notes.md", "from-a");
            wm.writeUtf8WorkspaceRelative(sessionB, "notes.md", "from-b");

            String readA = wm.readManagedWorkspaceFileUtf8(sessionA, "notes.md");
            String readB = wm.readManagedWorkspaceFileUtf8(sessionB, "notes.md");
            assertEquals("from-a", readA);
            assertEquals("from-b", readB);

            Path pathA = wm.resolveRuntimeDataPath(sessionA, "notes.md");
            Path pathB = wm.resolveRuntimeDataPath(sessionB, "notes.md");
            assertTrue(Files.exists(pathA), "session A file missing: " + pathA);
            assertTrue(Files.exists(pathB), "session B file missing: " + pathB);
            assertNotEquals(pathA.normalize(), pathB.normalize());
            assertTrue(pathA.toString().contains("thread-a") || pathA.toString().contains("alice"));
            assertTrue(pathB.toString().contains("thread-b") || pathB.toString().contains("bob"));
        } finally {
            agent.close();
        }
    }

    @Test
    void aguiProcessorExtractsLatestUserAndOverridesSessionId() {
        HarnessAgent agent = HarnessAgent.builder()
                .name("agui-probe")
                .sysPrompt("probe")
                .model(new StubModel("pong"))
                .toolkit(new Toolkit())
                .workspace(workspace.resolve("agui"))
                .disableToolsConfig()
                .disableShellTool()
                .enableSkillManageTool(false)
                .stateStore(new InMemoryAgentStateStore())
                .build();
        try {
            AtomicReference<String> resolverUser = new AtomicReference<>();
            AguiRuntimeContextResolver resolver = request -> {
                resolverUser.set("server-user");
                return RuntimeContext.builder()
                        .userId("server-user")
                        .sessionId("should-be-overwritten")
                        .build();
            };
            AgentResolver agentResolver = new AgentResolver() {
                @Override
                public Agent resolveAgent(String agentId, String threadId) {
                    return agent;
                }

                @Override
                public boolean hasMemory(RuntimeContext ctx) {
                    return true;
                }
            };
            AguiRequestProcessor processor = AguiRequestProcessor.builder()
                    .agentResolver(agentResolver)
                    .runtimeContextResolver(resolver)
                    .config(AguiAdapterConfig.builder().runTimeout(WAIT_TIMEOUT).build())
                    .build();

            RunAgentInput fullHistory = RunAgentInput.builder()
                    .threadId("client-thread-1")
                    .runId("run-1")
                    .messages(List.of(
                            AguiMessage.userMessage("m1", "你好"),
                            AguiMessage.assistantMessage("m2", "你好！"),
                            AguiMessage.userMessage("m3", "我叫小王")))
                    .build();
            RunAgentInput extracted = processor.extractLatestUserMessage(fullHistory);
            assertEquals(1, extracted.getMessages().size());
            assertEquals("我叫小王", extracted.getMessages().get(0).getTextContent());

            AguiRuntimeContextRequest<Void> request = AguiRuntimeContextRequest.<Void>builder()
                    .input(fullHistory)
                    .pathAgentId("default-assistant")
                    .build();
            AguiRequestProcessor.ProcessResult result = processor.process(request);
            assertEquals("server-user", resolverUser.get());
            assertEquals("client-thread-1", result.runtimeContext().getSessionId());
            assertEquals("server-user", result.runtimeContext().getUserId());

            List<AguiEvent> events = result.events().collectList().block(WAIT_TIMEOUT);
            assertNotNull(events);
            assertFalse(events.isEmpty());
        } finally {
            agent.close();
        }
    }

    @Test
    void agentProtocolCustomizerOverridesCallerUserId() throws Exception {
        Path taskDir = workspace.resolve("protocol-tasks");
        Files.createDirectories(taskDir);
        HarnessAgent agent = HarnessAgent.builder()
                .name("protocol-probe")
                .sysPrompt("probe")
                .model(new StubModel("done"))
                .toolkit(new Toolkit())
                .workspace(workspace.resolve("protocol-agent"))
                .disableToolsConfig()
                .disableShellTool()
                .enableSkillManageTool(false)
                .stateStore(new InMemoryAgentStateStore())
                .build();
        try {
            AtomicReference<AgentRequest> capturedRequest = new AtomicReference<>();
            AtomicReference<String> customizedUser = new AtomicReference<>();
            AgentFactory factory = request -> {
                capturedRequest.set(request);
                return agent;
            };
            RuntimeContextCustomizer customizer = (request, builder) -> {
                builder.userId("key-bound-user");
                builder.sessionId("key-tenant__" + request.taskId());
                customizedUser.set("key-bound-user");
            };
            AgentProtocolProperties properties = new AgentProtocolProperties();
            properties.setEnabled(false);
            properties.setHitlEnabled(false);
            properties.setStreamingEnabled(true);
            properties.setTaskStorePath(taskDir.toString());

            AgentProtocolTaskStore store = new AgentProtocolTaskStore(
                    factory,
                    new WorkspaceProtocolTaskRepository(taskDir),
                    new AgentProtocolTaskEventBus(16),
                    properties,
                    List.of(customizer));

            store.submit(
                    "task-1",
                    "default-assistant",
                    "hello",
                    Map.of("user_id", "spoofed-user", "stream", true));

            // waitFor 第二参是毫秒（不是 HTTP wait 的 timeout_seconds）。
            Map<String, Object> snapshot = store.waitFor("task-1", WAIT_TIMEOUT.toMillis());
            assertNotNull(snapshot);
            assertNotNull(capturedRequest.get());
            assertEquals("spoofed-user", capturedRequest.get().userId());
            assertEquals("key-bound-user", customizedUser.get());
            Object status = snapshot.get("status");
            assertNotNull(status);
            String statusText = String.valueOf(status);
            assertFalse("error".equalsIgnoreCase(statusText), "snapshot=" + snapshot);
            assertTrue(
                    "completed".equalsIgnoreCase(statusText)
                            || "success".equalsIgnoreCase(statusText)
                            || "finished".equalsIgnoreCase(statusText)
                            || "done".equalsIgnoreCase(statusText)
                            || "succeeded".equalsIgnoreCase(statusText),
                    "unexpected status: " + status + " snapshot=" + snapshot);
        } finally {
            agent.close();
        }
    }

    private static final class StubModel implements Model {
        private final String text;

        private StubModel(String text) {
            this.text = text;
        }

        @Override
        public Flux<ChatResponse> stream(
                List<Msg> messages,
                List<ToolSchema> tools,
                GenerateOptions options) {
            return Flux.just(ChatResponse.builder()
                    .content(List.of(TextBlock.builder().text(text).build()))
                    .finishReason("stop")
                    .build());
        }

        @Override
        public String getModelName() {
            return "stub";
        }
    }
}
