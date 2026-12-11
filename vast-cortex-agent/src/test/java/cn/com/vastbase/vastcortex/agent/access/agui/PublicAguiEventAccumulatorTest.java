package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.core.agui.AguiInterruptConstants;
import io.agentscope.core.agui.event.AguiEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PublicAguiEventAccumulatorTest {

    private static final String THREAD_ID = "t1";
    private static final String RUN_ID = "r1";
    private static final String CALL_ID = "call_1";

    @Test
    void toolCallEndAloneDoesNotMarkCompleted() {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        accumulator.onEvent(new AguiEvent.ToolCallStart(THREAD_ID, RUN_ID, CALL_ID, "grep_files"));
        accumulator.onEvent(new AguiEvent.ToolCallEnd(THREAD_ID, RUN_ID, CALL_ID));

        PublicAguiEventAccumulator.Snapshot snapshot = accumulator.seal();
        assertEquals(1, snapshot.toolSteps().size());
        assertFalse(snapshot.toolSteps().get(0).completed());
        assertEquals("", snapshot.toolSteps().get(0).detail());
    }

    @Test
    void toolCallResultKeepsDetailAfterPrecedingEnd() {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        accumulator.onEvent(new AguiEvent.ToolCallStart(THREAD_ID, RUN_ID, CALL_ID, "grep_files"));
        accumulator.onEvent(new AguiEvent.ToolCallEnd(THREAD_ID, RUN_ID, CALL_ID));
        accumulator.onEvent(new AguiEvent.ToolCallResult(
                THREAD_ID, RUN_ID, CALL_ID, "hit line 1\nhit line 2", "tool", "msg"));

        PublicAguiEventAccumulator.Snapshot snapshot = accumulator.seal();
        assertEquals(1, snapshot.toolSteps().size());
        assertTrue(snapshot.toolSteps().get(0).completed());
        assertEquals("hit line 1\nhit line 2", snapshot.toolSteps().get(0).detail());
    }

    @Test
    void runFinishedInterruptPersistsAskingAndPendingConfirms() {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        accumulator.onEvent(new AguiEvent.ToolCallStart(THREAD_ID, RUN_ID, CALL_ID, "execute"));
        Map<String, Object> metadata = Map.of(
                AguiInterruptConstants.METADATA_TOOL_NAME, "execute",
                AguiInterruptConstants.METADATA_TOOL_INPUT, Map.of("command", "ls"));
        AguiEvent.Interrupt interrupt = new AguiEvent.Interrupt(
                "intr-1",
                AguiInterruptConstants.TOOL_CALL_INTERRUPT_REASON,
                "需要确认",
                CALL_ID,
                null,
                null,
                metadata);
        accumulator.onEvent(new AguiEvent.RunFinished(
                THREAD_ID,
                RUN_ID,
                null,
                new AguiEvent.RunFinishedInterruptOutcome(List.of(interrupt))));

        PublicAguiEventAccumulator.Snapshot snapshot = accumulator.seal();
        assertEquals(FinishReason.ASKING, snapshot.finishReason());
        assertFalse(snapshot.finishReason().isFailed());
        assertEquals(AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE, snapshot.errorCode());
        List<Map<String, Object>> pending =
                JsonUtils.fromJson(snapshot.errorMessage(), new TypeReference<>() {
                });
        assertEquals(1, pending.size());
        assertEquals("intr-1", pending.get(0).get("interruptId"));
        assertEquals(CALL_ID, pending.get(0).get("id"));
        assertEquals("execute", pending.get(0).get("name"));
        assertEquals(1, snapshot.toolSteps().size());
        assertFalse(snapshot.toolSteps().get(0).completed());
    }

    @Test
    void resumeResultWithoutStartStillKeepsDetail() {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        accumulator.onEvent(new AguiEvent.ToolCallResult(
                THREAD_ID, RUN_ID, CALL_ID, "hitl_probe=1", "tool", "msg"));

        PublicAguiEventAccumulator.Snapshot snapshot = accumulator.seal();
        assertEquals(1, snapshot.toolSteps().size());
        assertTrue(snapshot.toolSteps().get(0).completed());
        assertEquals("hitl_probe=1", snapshot.toolSteps().get(0).detail());
    }

    @Test
    void markAbortedDoesNotOverwriteAsking() {
        PublicAguiEventAccumulator accumulator = new PublicAguiEventAccumulator();
        AguiEvent.Interrupt interrupt = new AguiEvent.Interrupt(
                "intr-1",
                AguiInterruptConstants.TOOL_CALL_INTERRUPT_REASON,
                null,
                CALL_ID,
                null,
                null,
                Map.of(AguiInterruptConstants.METADATA_TOOL_NAME, "execute"));
        accumulator.onEvent(new AguiEvent.RunFinished(
                THREAD_ID,
                RUN_ID,
                null,
                new AguiEvent.RunFinishedInterruptOutcome(List.of(interrupt))));
        accumulator.markAborted();

        PublicAguiEventAccumulator.Snapshot snapshot = accumulator.seal();
        assertEquals(FinishReason.ASKING, snapshot.finishReason());
    }
}
