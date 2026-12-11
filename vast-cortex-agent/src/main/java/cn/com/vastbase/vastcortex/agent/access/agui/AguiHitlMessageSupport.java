package cn.com.vastbase.vastcortex.agent.access.agui;

import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 将落库的 HITL interrupt 载荷译成消息列表字段（控制台 / 对外历史共用）。
 */
public final class AguiHitlMessageSupport {

    private static final TypeReference<List<Map<String, Object>>> PENDING_LIST =
            new TypeReference<>() {
            };

    private AguiHitlMessageSupport() {
    }

    public static boolean isAwaitingConfirm(String finishReasonWire) {
        return FinishReason.isAwaitingConfirmWireValue(finishReasonWire);
    }

    /**
     * 消息列表是否露出确认 UI：仅会话末条且仍为 ASKING。
     * 其后已有续跑/新消息的旧 ASKING 视为已消化（含 resume 未改写旧行的脏数据）。
     */
    public static boolean shouldExposeAwaitingConfirm(
            String finishReasonWire, boolean isLatestMessage) {
        return isLatestMessage && isAwaitingConfirm(finishReasonWire);
    }

    /**
     * 解析 pending confirms；非 ASKING 或非 agui_interrupt 载荷时返回空列表。
     */
    public static List<Map<String, Object>> parsePendingConfirms(
            String finishReasonWire, String errorCode, String errorMessage) {
        if (!isAwaitingConfirm(finishReasonWire)) {
            return List.of();
        }
        if (errorCode == null
                || !AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE.equals(errorCode.trim())) {
            return List.of();
        }
        List<Map<String, Object>> raw = JsonUtils.fromJson(errorMessage, PENDING_LIST);
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> item : raw) {
            Map<String, Object> normalized = normalizeConfirm(item);
            if (normalized != null) {
                out.add(normalized);
            }
        }
        return out;
    }

    /**
     * ASKING 消息的 error_* 仅作载荷，SHALL NOT 当作失败文案露出。
     */
    public static boolean shouldExposeErrorFields(String finishReasonWire) {
        return !isAwaitingConfirm(finishReasonWire);
    }

    private static Map<String, Object> normalizeConfirm(Map<String, Object> item) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        Object interruptIdObj = item.get("interruptId");
        if (interruptIdObj == null || interruptIdObj.toString().isBlank()) {
            return null;
        }
        String interruptId = interruptIdObj.toString().trim();
        Object idObj = item.get("id");
        String id = idObj == null || idObj.toString().isBlank()
                ? interruptId
                : idObj.toString().trim();
        Object nameObj = item.get("name");
        String name = nameObj == null || nameObj.toString().isBlank()
                ? id
                : nameObj.toString().trim();
        Map<String, Object> input = Map.of();
        Object inputObj = item.get("input");
        if (inputObj instanceof Map<?, ?> map) {
            Map<String, Object> copied = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                copied.put(entry.getKey().toString(), entry.getValue());
            }
            input = copied;
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("interruptId", interruptId);
        row.put("name", name);
        row.put("input", input);
        return row;
    }
}
