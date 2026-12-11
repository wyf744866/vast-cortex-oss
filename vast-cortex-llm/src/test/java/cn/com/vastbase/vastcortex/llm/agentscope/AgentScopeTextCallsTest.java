package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.ChatUsage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.extensions.model.openai.exception.InternalServerException;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 多帧流式：正文分片 + 空 usage 末帧必须拼成全文，不能只取末帧。 */
class AgentScopeTextCallsTest {

    @Test
    void joinsDeltaFramesAndIgnoresEmptyUsageTrailer() {
        Model model = new MultiFrameModel();

        String text = AgentScopeTextCalls.callUser(model, "hi", null, null);

        assertEquals("Hello World", text);
    }

    @Test
    void blockCollectUpgradesAgentscope503() {
        Mono<List<ChatResponse>> failing = Mono.error(new InternalServerException(
                "OpenAI API request failed with status 503 | upstream", 503, null, null));
        VastCortexLLMUnavailableException e = assertThrows(VastCortexLLMUnavailableException.class,
                () -> AgentScopeTextCalls.blockCollect(failing));
        assertTrue(e.getMessage().contains("503"));
    }

    @Test
    void joinTextHelperConcatenatesAcrossFrames() {
        ChatResponse chunk1 = ChatResponse.builder()
                .content(List.of(TextBlock.builder().text("ab").build()))
                .build();
        ChatResponse chunk2 = ChatResponse.builder()
                .content(List.of(TextBlock.builder().text("cd").build()))
                .build();
        ChatResponse usageOnly = ChatResponse.builder()
                .content(List.of())
                .usage(ChatUsage.builder().inputTokens(1).outputTokens(1).build())
                .build();

        assertEquals("abcd", AgentScopeTextCalls.joinText(List.of(chunk1, chunk2, usageOnly)));
        assertEquals("", AgentScopeTextCalls.joinText(List.of()));
        assertEquals("", AgentScopeTextCalls.joinText(null));
    }

    private static final class MultiFrameModel implements Model {
        @Override
        public Flux<ChatResponse> stream(List<Msg> msgs, List<ToolSchema> tools, GenerateOptions options) {
            return Flux.just(
                    ChatResponse.builder()
                            .content(List.of(TextBlock.builder().text("Hello ").build()))
                            .build(),
                    ChatResponse.builder()
                            .content(List.of(TextBlock.builder().text("World").build()))
                            .build(),
                    ChatResponse.builder()
                            .content(List.of())
                            .usage(ChatUsage.builder().inputTokens(3).outputTokens(2).build())
                            .build());
        }

        @Override
        public String getModelName() {
            return "multi-frame";
        }
    }
}
