package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.session.history.AgentSessionHistoryConstants;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import io.agentscope.core.agui.AguiInterruptConstants;
import io.agentscope.core.agui.event.AguiEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 从 AG-UI 出站事件累积 assistant 正文与工具步骤，供落库。
 * <p>
 * {@code RUN_FINISHED} 且 outcome 为 interrupt 时落 {@link FinishReason#ASKING}，
 * 并把 resume 所需的 pending confirms 写入 {@code error_code}/{@code error_message}。
 */
public final class PublicAguiEventAccumulator {

    private final Object lock = new Object();
    private final StringBuilder content = new StringBuilder();
    private final List<AgentToolStepSnapshot> toolSteps = new ArrayList<>();
    private final Map<String, Integer> toolCallIndexById = new HashMap<>();
    private String errorCode;
    private String errorMessage;
    private FinishReason finishReason = FinishReason.DONE;
    private boolean sealed;

    public void onEvent(AguiEvent event) {
        if (event == null) {
            return;
        }
        synchronized (lock) {
            if (sealed) {
                return;
            }
            if (event instanceof AguiEvent.TextMessageContent text) {
                appendDelta(text.delta());
                return;
            }
            if (event instanceof AguiEvent.TextMessageChunk chunk) {
                appendDelta(chunk.delta());
                return;
            }
            if (event instanceof AguiEvent.ToolCallStart start) {
                String name = start.toolCallName();
                String callId = start.toolCallId();
                if (name != null && !name.isBlank()
                        && toolSteps.size() < AgentSessionHistoryConstants.MESSAGE_TOOL_STEPS_MAX_COUNT) {
                    toolCallIndexById.put(callId, toolSteps.size());
                    toolSteps.add(new AgentToolStepSnapshot(name, "", false));
                }
                return;
            }
            if (event instanceof AguiEvent.ToolCallEnd) {
                // AG-UI TOOL_CALL_END = 入参流结束，不是执行结束；过早 completed 会丢掉 RESULT 正文
                return;
            }
            if (event instanceof AguiEvent.ToolCallResult result) {
                completeTool(result.toolCallId(), result.content());
                return;
            }
            if (event instanceof AguiEvent.RunFinished finished) {
                applyRunFinished(finished);
                return;
            }
            if (event instanceof AguiEvent.RunError error) {
                finishReason = FinishReason.ERROR;
                errorCode = error.code();
                errorMessage = error.message();
            }
        }
    }

    public void markAborted() {
        synchronized (lock) {
            if (sealed) {
                return;
            }
            // 已 ASKING / ERROR 时不覆盖为 aborted（断线回调晚于 RUN_FINISHED 时）
            if (finishReason == FinishReason.DONE) {
                finishReason = FinishReason.ABORTED;
            }
        }
    }

    public Snapshot seal() {
        synchronized (lock) {
            if (sealed) {
                return null;
            }
            sealed = true;
            return new Snapshot(
                    content.toString(),
                    List.copyOf(toolSteps),
                    finishReason,
                    errorCode,
                    errorMessage);
        }
    }

    private void applyRunFinished(AguiEvent.RunFinished finished) {
        AguiEvent.RunFinishedOutcome outcome = finished.outcome();
        if (!(outcome instanceof AguiEvent.RunFinishedInterruptOutcome interruptOutcome)) {
            return;
        }
        finishReason = FinishReason.ASKING;
        errorCode = AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE;
        errorMessage = JsonUtils.toJson(toPendingConfirmMaps(interruptOutcome.interrupts()));
    }

    private static List<Map<String, Object>> toPendingConfirmMaps(List<AguiEvent.Interrupt> interrupts) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (interrupts == null || interrupts.isEmpty()) {
            return rows;
        }
        for (AguiEvent.Interrupt interrupt : interrupts) {
            if (interrupt == null) {
                continue;
            }
            String interruptId = interrupt.id();
            if (interruptId == null || interruptId.isBlank()) {
                continue;
            }
            if (rows.size() >= AgentSessionConstants.SESSION_RESUME_MAX_COUNT) {
                break;
            }
            String toolCallId = interrupt.toolCallId();
            String name = "";
            Map<String, Object> input = Map.of();
            Map<String, Object> metadata = interrupt.metadata();
            if (metadata != null) {
                Object toolName = metadata.get(AguiInterruptConstants.METADATA_TOOL_NAME);
                if (toolName != null && !toolName.toString().isBlank()) {
                    name = toolName.toString().trim();
                }
                Object toolInput = metadata.get(AguiInterruptConstants.METADATA_TOOL_INPUT);
                if (toolInput instanceof Map<?, ?> map) {
                    Map<String, Object> copied = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (entry.getKey() == null) {
                            continue;
                        }
                        copied.put(entry.getKey().toString(), entry.getValue());
                    }
                    input = copied;
                }
            }
            if (name.isEmpty()) {
                if (toolCallId != null && !toolCallId.isBlank()) {
                    name = toolCallId.trim();
                } else {
                    name = interruptId.trim();
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", toolCallId != null && !toolCallId.isBlank() ? toolCallId.trim() : interruptId.trim());
            row.put("interruptId", interruptId.trim());
            row.put("name", name);
            row.put("input", input);
            rows.add(row);
        }
        return rows;
    }

    private void appendDelta(String delta) {
        if (delta != null && !delta.isEmpty()) {
            content.append(delta);
        }
    }

    private void completeTool(String toolCallId, String detail) {
        if (toolCallId == null || toolCallId.isBlank()) {
            return;
        }
        Integer index = toolCallIndexById.get(toolCallId);
        if (index == null || index < 0 || index >= toolSteps.size()) {
            // resume 常只下发 RESULT；补一条已完成步骤，便于回填原气泡
            if (toolSteps.size() < AgentSessionHistoryConstants.MESSAGE_TOOL_STEPS_MAX_COUNT) {
                String safeDetail = detail == null ? "" : detail;
                toolCallIndexById.put(toolCallId, toolSteps.size());
                toolSteps.add(new AgentToolStepSnapshot(toolCallId.trim(), safeDetail, true));
            }
            return;
        }
        AgentToolStepSnapshot step = toolSteps.get(index);
        if (step.completed()) {
            return;
        }
        String safeDetail = detail == null ? step.detail() : detail;
        toolSteps.set(index, new AgentToolStepSnapshot(step.name(), safeDetail, true));
    }

    public record Snapshot(
            String content,
            List<AgentToolStepSnapshot> toolSteps,
            FinishReason finishReason,
            String errorCode,
            String errorMessage) {
    }
}
