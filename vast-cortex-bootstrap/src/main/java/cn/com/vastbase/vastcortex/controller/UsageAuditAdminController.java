package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import cn.com.vastbase.vastcortex.platform.usage.dto.UsageQuery;
import cn.com.vastbase.vastcortex.platform.usage.service.UsageAuditQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * 用量审计管理面查询。仅控制台 JWT；USER 由服务端强制收窄到本人 Agent Run。
 */
@Tag(name = "用量审计", description = "网关用量与 Agent Run 审计查询。需控制台 JWT。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/usage")
public class UsageAuditAdminController {

    private final UsageAuditQueryService queryService;

    public UsageAuditAdminController(UsageAuditQueryService queryService) {
        this.queryService = queryService;
    }

    @Operation(summary = "用量汇总")
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/summary")
    public Map<String, Object> summary(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            HttpServletRequest request) {
        return queryService.summary(buildQuery(request, from, to, null, null, null, null, null, null, null, null));
    }

    @Operation(summary = "网关用量明细")
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/gateway-logs")
    public Map<String, Object> gatewayLogs(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize,
            @RequestParam(value = "apiKeyName", required = false) String apiKeyName,
            @RequestParam(value = "requestedAlias", required = false) String requestedAlias,
            @RequestParam(value = "endpoint", required = false) String endpoint,
            @RequestParam(value = "status", required = false) String status,
            HttpServletRequest request) {
        return queryService.listGatewayLogs(buildQuery(
                request, from, to, page, pageSize, apiKeyName, requestedAlias, endpoint, status, null, null));
    }

    @Operation(summary = "Agent Run 审计明细")
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/agent-runs")
    public Map<String, Object> agentRuns(
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize,
            @RequestParam(value = "source", required = false) String source,
            @RequestParam(value = "agentId", required = false) String agentId,
            @RequestParam(value = "userId", required = false) String userId,
            @RequestParam(value = "apiKeyName", required = false) String apiKeyName,
            @RequestParam(value = "status", required = false) String status,
            HttpServletRequest request) {
        UsageQuery query = buildQuery(
                request, from, to, page, pageSize, apiKeyName, null, null, status, source, agentId);
        query.setUserId(userId);
        if (!query.isAdminView()) {
            query.setUserId(query.getScopedUserId());
        }
        return queryService.listAgentRuns(query);
    }

    private UsageQuery buildQuery(
            HttpServletRequest request,
            String from,
            String to,
            Integer page,
            Integer pageSize,
            String apiKeyName,
            String requestedAlias,
            String endpoint,
            String status,
            String source,
            String agentId) {
        CurrentUser user = AgentAuthAttributes.requireCurrentUser(request);
        UsageQuery query = new UsageQuery();
        query.setFrom(parseTime(from));
        query.setTo(parseTime(to));
        query.setPage(page);
        query.setPageSize(pageSize);
        query.setApiKeyName(apiKeyName);
        query.setRequestedAlias(requestedAlias);
        query.setEndpoint(endpoint);
        query.setStatus(status);
        query.setSource(source);
        query.setAgentId(agentId);
        boolean admin = user.isAdminOrAbove();
        query.setAdminView(admin);
        if (!admin) {
            query.setScopedUserId(user.getId());
        }
        return query;
    }

    private static Instant parseTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim();
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ignored) {
            // 继续尝试其它格式
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ignored) {
            // 继续尝试本地时间
        }
        try {
            return LocalDateTime.parse(text.replace(' ', 'T')).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException e) {
            throw new VastCortexBadRequestException("invalid time: " + text);
        }
    }
}
