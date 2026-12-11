package cn.com.vastbase.vastcortex.agent.access.session;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class PublicAgentTurnRecorderTest {

    private AgentSessionHistoryService historyService;
    private PublicAgentTurnRecorder recorder;
    private PublicAgentIdentity identity;

    @BeforeEach
    void setUp() {
        historyService = mock(AgentSessionHistoryService.class);
        recorder = new PublicAgentTurnRecorder(historyService);
        identity = PublicAgentIdentity.fromApiKey("ak-1", "alice");
    }

    @Test
    void beginUserTurnWritesSource() {
        recorder.beginUserTurn(
                identity, "thread-1", "hi", "chat-1", AgentSessionSource.AGUI);

        verify(historyService).beginTurn(
                eq("key-ak-1"),
                eq("alice"),
                eq("thread-1"),
                eq("hi"),
                isNull(),
                eq("chat-1"),
                eq(AgentSessionSource.AGUI));
    }

    @Test
    void bindAndFinishDelegateToHistory() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of("p", "chat-1", true, List.of());

        recorder.bindAgentIfAbsent(
                identity, "thread-1", "ops", snapshot, AgentSessionSource.AGUI);
        recorder.finishAssistantTurn(
                identity, "thread-1", "ok", "chat-1", FinishReason.DONE, null, null);

        verify(historyService).bindAgentIfAbsent(
                "key-ak-1", "alice", "thread-1", "ops", snapshot, AgentSessionSource.AGUI);
        verify(historyService).finishTurn(
                eq("key-ak-1"),
                eq("alice"),
                eq("thread-1"),
                eq("ok"),
                isNull(),
                eq(List.of()),
                isNull(),
                eq("chat-1"),
                eq(FinishReason.DONE),
                isNull(),
                isNull());
    }
}
