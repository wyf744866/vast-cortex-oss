package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import io.agentscope.core.agent.AgentBase;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.util.context.Context;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 探针：会话选定模型必须经 {@link AgentBase#RUNTIME_CONTEXT_KEY} 传到 HotSwapModelWrapper。
 */
class HotSwapModelSelectionPropagationTest {

    @Test
    void streamResolvesSelectionFromRuntimeContextKey() {
        AtomicReference<ChatModelSelection> seen = new AtomicReference<>();
        AgentScopeModelFactory recordingFactory = recordingFactory(seen);
        Model hot = recordingFactory.hotSwapModel(() -> 0);

        RuntimeContext runtimeContext = RuntimeContext.builder()
                .userId("u1")
                .sessionId("s1")
                .put(ChatModelSelection.class, new ChatModelSelection("selected-id"))
                .build();

        hot.stream(List.of(), List.of(), null)
                .contextWrite(Context.of(AgentBase.RUNTIME_CONTEXT_KEY, runtimeContext))
                .blockLast();

        ChatModelSelection captured = seen.get();
        assertEquals("selected-id", captured.modelId());
    }

    @Test
    void streamFallsBackToSystemDefaultWhenContextMissing() {
        AtomicReference<ChatModelSelection> seen = new AtomicReference<>();
        AgentScopeModelFactory recordingFactory = recordingFactory(seen);

        recordingFactory.hotSwapModel(() -> 0)
                .stream(List.of(), List.of(), null)
                .blockLast();

        assertSame(ChatModelSelection.SYSTEM_DEFAULT, seen.get());
        assertTrue(seen.get().isSystemDefault());
    }

    private static AgentScopeModelFactory recordingFactory(AtomicReference<ChatModelSelection> seen) {
        ChatGateway gateway = mock(ChatGateway.class);
        return new AgentScopeModelFactory(gateway, new LlmProperties()) {
            @Override
            public Model resolve(ChatModelSelection selection, int maxTokens) {
                seen.set(selection);
                return emptyModel();
            }
        };
    }

    private static Model emptyModel() {
        return new Model() {
            @Override
            public Flux<ChatResponse> stream(List<Msg> msgs, List<ToolSchema> tools, GenerateOptions options) {
                return Flux.empty();
            }

            @Override
            public String getModelName() {
                return "probe";
            }
        };
    }
}
