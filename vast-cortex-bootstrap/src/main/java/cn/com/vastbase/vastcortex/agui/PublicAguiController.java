package cn.com.vastbase.vastcortex.agui;

import cn.com.vastbase.vastcortex.agent.access.PublicAgentConstants;
import cn.com.vastbase.vastcortex.agent.access.PublicAgentIdentity;
import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiRunOutcome;
import cn.com.vastbase.vastcortex.agent.access.agui.PublicAguiRunService;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import io.agentscope.core.agui.model.RunAgentInput;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 对外 AG-UI 入口：业务 Key 鉴权（拦截器），终端用户取自 {@code X-End-User-Id}。
 */
@Tag(name = "Public AG-UI", description = "对外编排 Agent 对话（AG-UI SSE）")
@RestController
@RequestMapping("/api/v1/agui")
public class PublicAguiController {

    private static final Logger log = LoggerFactory.getLogger(PublicAguiController.class);

    private final PublicAguiRunService runService;
    private final PublicAguiSseBridge sseBridge;

    public PublicAguiController(PublicAguiRunService runService, PublicAguiSseBridge sseBridge) {
        this.runService = runService;
        this.sseBridge = sseBridge;
    }

    @Operation(summary = "AG-UI RunAgent",
            description = "Bearer vc_…；可选 X-End-User-Id（缺省 default）。响应 text/event-stream。")
    @PostMapping(value = "/{agentId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter run(
            @PathVariable String agentId,
            @RequestBody RunAgentInput input,
            HttpServletRequest request) {
        String apiKeyId = ApiKeyAuditSupport.apiKeyIdOf(request);
        if (apiKeyId == null) {
            throw new VastCortexBadRequestException("api key id is required");
        }
        String endUserHeader = request.getHeader(PublicAgentConstants.END_USER_ID_HEADER);
        PublicAgentIdentity identity = PublicAgentIdentity.fromApiKey(apiKeyId, endUserHeader);
        try {
            PublicAguiRunOutcome outcome = runService.open(identity, agentId, input);
            return sseBridge.bridge(identity, outcome);
        } catch (VastCortexException ex) {
            log.warn("AG-UI rejected before stream agentId={} error={} message={}",
                    agentId, ex.getErrorCode(), ex.getMessage());
            throw ex;
        }
    }
}
