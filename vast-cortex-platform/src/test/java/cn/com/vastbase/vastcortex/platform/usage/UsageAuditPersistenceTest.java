package cn.com.vastbase.vastcortex.platform.usage;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.platform.usage.config.UsageProperties;
import cn.com.vastbase.vastcortex.platform.usage.dto.AgentRunAuditWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.dto.GatewayUsageWriteRequest;
import cn.com.vastbase.vastcortex.platform.usage.dto.UsageQuery;
import cn.com.vastbase.vastcortex.platform.usage.entity.AgentRunAudit;
import cn.com.vastbase.vastcortex.platform.usage.entity.GatewayUsageLog;
import cn.com.vastbase.vastcortex.platform.usage.mapper.AgentRunAuditMapper;
import cn.com.vastbase.vastcortex.platform.usage.mapper.GatewayUsageLogMapper;
import cn.com.vastbase.vastcortex.platform.usage.model.UsageAuditConstants;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.AgentRunAuditServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.GatewayUsageLogServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.UsageAuditQueryServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.service.impl.UsageAuditRetentionServiceImpl;
import cn.com.vastbase.vastcortex.platform.usage.support.UsageAuditExecutors;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * H2 用量持久化：NULL token、USER 收窄、过期清理、零泄密字段。
 */
class UsageAuditPersistenceTest {

    private UsageAuditExecutors executors;
    private GatewayUsageLogMapper gatewayMapper;
    private AgentRunAuditMapper agentMapper;
    private GatewayUsageLogServiceImpl gatewayService;
    private AgentRunAuditServiceImpl agentService;
    private UsageAuditQueryServiceImpl queryService;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        DataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:usage_audit_" + System.nanoTime() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "sa",
                "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE SCHEMA IF NOT EXISTS vast_cortex");
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_gateway_usage_log (
                    id BIGSERIAL PRIMARY KEY,
                    request_id VARCHAR(64) NOT NULL UNIQUE,
                    api_key_id VARCHAR(64),
                    api_key_name VARCHAR(128),
                    endpoint VARCHAR(32) NOT NULL,
                    requested_alias VARCHAR(64),
                    resolved_provider VARCHAR(128),
                    resolved_model VARCHAR(128),
                    stream BOOLEAN NOT NULL DEFAULT FALSE,
                    status VARCHAR(16) NOT NULL,
                    http_status INTEGER,
                    error_code VARCHAR(64),
                    prompt_tokens INTEGER,
                    completion_tokens INTEGER,
                    total_tokens INTEGER,
                    latency_ms INTEGER,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        jdbc.execute("""
                CREATE TABLE vast_cortex.vc_agent_run_audit (
                    id BIGSERIAL PRIMARY KEY,
                    run_id VARCHAR(128) NOT NULL UNIQUE,
                    session_id VARCHAR(128),
                    source VARCHAR(16) NOT NULL,
                    agent_id VARCHAR(64),
                    agent_name VARCHAR(128),
                    user_id VARCHAR(64),
                    end_user_id VARCHAR(128),
                    api_key_id VARCHAR(64),
                    api_key_name VARCHAR(128),
                    sandbox_mode VARCHAR(16),
                    status VARCHAR(16) NOT NULL,
                    error_code VARCHAR(64),
                    tool_call_count INTEGER NOT NULL DEFAULT 0,
                    tool_summary TEXT,
                    prompt_tokens INTEGER,
                    completion_tokens INTEGER,
                    total_tokens INTEGER,
                    latency_ms INTEGER,
                    started_at TIMESTAMP,
                    finished_at TIMESTAMP,
                    turn_id VARCHAR(64),
                    turn_started_at TIMESTAMP,
                    turn_tool_call_count INTEGER,
                    turn_tool_summary TEXT,
                    turn_prompt_tokens INTEGER,
                    turn_completion_tokens INTEGER,
                    turn_total_tokens INTEGER,
                    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                )
                """);
        gatewayMapper = MybatisH2Support.mapper(ds, GatewayUsageLogMapper.class);
        agentMapper = MybatisH2Support.mapper(ds, AgentRunAuditMapper.class);
        executors = new UsageAuditExecutors();
        gatewayService = new GatewayUsageLogServiceImpl(gatewayMapper, executors);
        agentService = new AgentRunAuditServiceImpl(agentMapper, executors);
        queryService = new UsageAuditQueryServiceImpl(gatewayMapper, agentMapper, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        executors.shutdown();
    }

    @Test
    void missingTokensStayNullAndSecretsAreNotStored() throws Exception {
        GatewayUsageWriteRequest request = new GatewayUsageWriteRequest();
        request.setRequestId("req-ocr-1");
        request.setApiKeyId("key-1");
        request.setApiKeyName("proj-ocr");
        request.setEndpoint(UsageAuditConstants.ENDPOINT_OCR);
        request.setRequestedAlias("ocr");
        request.setStream(false);
        request.setStatus(UsageAuditConstants.STATUS_SUCCESS);
        request.setHttpStatus(200);
        request.setLatencyMs(12);
        gatewayService.recordAsync(request);
        waitForGateway("req-ocr-1");

        GatewayUsageLog row = gatewayMapper.selectList(null).get(0);
        assertNull(row.getPromptTokens());
        assertNull(row.getCompletionTokens());
        assertNull(row.getTotalTokens());
        String dump = String.valueOf(row.getApiKeyName()) + row.getRequestedAlias() + row.getResolvedModel();
        assertFalse(dump.contains("vc_"));
        assertFalse(dump.contains("prompt-secret"));
    }

    @Test
    void userScopeHidesOtherRunsAndGatewaySummary() throws Exception {
        insertAgent("run-a", "user-a", Instant.now());
        insertAgent("run-b", "user-b", Instant.now());
        insertGateway("req-g", Instant.now());

        UsageQuery userQuery = new UsageQuery();
        userQuery.setAdminView(false);
        userQuery.setScopedUserId("user-a");
        userQuery.setUserId("user-b");
        Map<String, Object> summary = queryService.summary(userQuery);
        assertNull(summary.get("gateway"));
        @SuppressWarnings("unchecked")
        Map<String, Object> agent = (Map<String, Object>) summary.get("agent");
        assertEquals(1L, ((Number) agent.get("total")).longValue());

        Map<String, Object> runs = queryService.listAgentRuns(userQuery);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) runs.get("items");
        assertEquals(1, items.size());
        assertEquals("run-a", items.get(0).get("runId"));
    }

    @Test
    void retentionDeletesOnlyExpiredRows() {
        Instant old = Instant.now().minus(91, ChronoUnit.DAYS);
        Instant recent = Instant.now().minus(1, ChronoUnit.DAYS);
        insertGatewayAt("req-old", old);
        insertGatewayAt("req-new", recent);
        insertAgent("run-old", "user-a", old);
        insertAgent("run-new", "user-a", recent);

        UsageProperties properties = new UsageProperties();
        properties.setRetentionDays(90);
        UsageAuditRetentionServiceImpl retention =
                new UsageAuditRetentionServiceImpl(properties, gatewayMapper, agentMapper);
        retention.cleanupExpired();

        assertEquals(1, gatewayMapper.selectList(null).size());
        assertEquals("req-new", gatewayMapper.selectList(null).get(0).getRequestId());
        assertEquals(1, agentMapper.selectList(null).size());
        assertEquals("run-new", agentMapper.selectList(null).get(0).getRunId());
    }

    @Test
    void nonPositiveRetentionKeepsAllRows() {
        insertGatewayAt("req-keep", Instant.now().minus(200, ChronoUnit.DAYS));
        UsageProperties properties = new UsageProperties();
        properties.setRetentionDays(0);
        new UsageAuditRetentionServiceImpl(properties, gatewayMapper, agentMapper).cleanupExpired();
        assertEquals(1, gatewayMapper.selectList(null).size());
    }

    @Test
    void crossOwnerCannotOverwriteExistingRun() throws Exception {
        AgentRunAuditWriteRequest first = agentWrite("shared-run", "key-a", "user-a");
        first.setStatus("COMPLETED");
        first.setToolCallCount(2);
        first.setToolSummary("[{\"name\":\"search\",\"success\":2,\"failure\":0}]");
        agentService.recordAsync(first);
        waitForAgent("shared-run");

        AgentRunAuditWriteRequest attacker = agentWrite("shared-run", "key-b", "user-b");
        attacker.setStatus("FAILED");
        attacker.setApiKeyName("other-proj");
        agentService.recordAsync(attacker);
        Thread.sleep(200);

        AgentRunAudit row = findAgent("shared-run");
        assertEquals("key-a", row.getApiKeyId());
        assertEquals("user-a", row.getEndUserId());
        assertEquals("COMPLETED", row.getStatus());
        assertEquals(2, row.getToolCallCount());
    }

    @Test
    void missingIdentityDoesNotMatchPresentOwner() throws Exception {
        AgentRunAuditWriteRequest first = agentWrite("run-owner", "key-a", "user-a");
        first.setTurnId("turn-1");
        agentService.recordAsync(first);
        waitForAgent("run-owner");

        AgentRunAuditWriteRequest missingEndUser = agentWrite("run-owner", "key-a", "user-a");
        missingEndUser.setEndUserId(null);
        missingEndUser.setStatus("FAILED");
        missingEndUser.setTurnId("turn-2");
        agentService.recordAsync(missingEndUser);
        Thread.sleep(200);

        AgentRunAudit row = findAgent("run-owner");
        assertEquals("COMPLETED", row.getStatus());
        assertEquals("user-a", row.getEndUserId());
    }

    @Test
    void protocolHitlResumeSecondWriteKeepsCumulativeUsage() throws Exception {
        Instant turn1Start = Instant.now().minusSeconds(40);
        Instant turn1Finish = Instant.now().minusSeconds(30);
        AgentRunAuditWriteRequest turn1 = agentWrite("run-proto-hitl", "key-a", "user-a");
        turn1.setSource("agent_protocol");
        turn1.setTurnId("turn-1");
        turn1.setStatus("COMPLETED");
        turn1.setErrorCode("agui_interrupt");
        turn1.setToolCallCount(1);
        turn1.setToolSummary("[{\"name\":\"ask_user\",\"success\":1,\"failure\":0}]");
        turn1.setPromptTokens(3);
        turn1.setCompletionTokens(4);
        turn1.setTotalTokens(7);
        turn1.setStartedAt(turn1Start);
        turn1.setFinishedAt(turn1Finish);
        agentService.recordAsync(turn1);
        waitForAgent("run-proto-hitl");

        Instant turn2Start = Instant.now().minusSeconds(10);
        Instant turn2MiddlewareFinish = Instant.now().minusSeconds(4);
        AgentRunAuditWriteRequest turn2Middleware = agentWrite("run-proto-hitl", "key-a", "user-a");
        turn2Middleware.setSource("agent_protocol");
        turn2Middleware.setTurnId("turn-2");
        turn2Middleware.setStatus("COMPLETED");
        turn2Middleware.setErrorCode(null);
        turn2Middleware.setToolCallCount(1);
        turn2Middleware.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Middleware.setPromptTokens(5);
        turn2Middleware.setCompletionTokens(6);
        turn2Middleware.setTotalTokens(11);
        turn2Middleware.setStartedAt(turn2Start);
        turn2Middleware.setFinishedAt(turn2MiddlewareFinish);
        agentService.recordAsync(turn2Middleware);
        waitForAgentTools("run-proto-hitl", 2);

        AgentRunAuditWriteRequest turn2Terminal = agentWrite("run-proto-hitl", "key-a", "user-a");
        turn2Terminal.setSource("agent_protocol");
        turn2Terminal.setTurnId("turn-2");
        turn2Terminal.setStatus("COMPLETED");
        turn2Terminal.setErrorCode(null);
        turn2Terminal.setToolCallCount(1);
        turn2Terminal.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Terminal.setPromptTokens(5);
        turn2Terminal.setCompletionTokens(6);
        turn2Terminal.setTotalTokens(11);
        turn2Terminal.setStartedAt(turn2Start);
        turn2Terminal.setFinishedAt(Instant.now());
        agentService.recordAsync(turn2Terminal);
        waitForAgentStatus("run-proto-hitl", "COMPLETED", null);

        AgentRunAudit row = findAgent("run-proto-hitl");
        assertEquals(turn1Start.toEpochMilli(), row.getStartedAt().toEpochMilli());
        assertEquals(2, row.getToolCallCount());
        assertTrue(row.getToolSummary().contains("ask_user"));
        assertTrue(row.getToolSummary().contains("search"));
        assertEquals(18, row.getTotalTokens());
        assertEquals("COMPLETED", row.getStatus());
        assertNull(row.getErrorCode());
    }

    @Test
    void resumeTurnWithoutUsageKeepsEarlierTokenTotals() {
        Instant turn1Start = Instant.now().minusSeconds(40);
        Instant turn1Finish = Instant.now().minusSeconds(30);
        AgentRunAuditWriteRequest turn1 = agentWrite("run-null-tokens", "key-a", "user-a");
        turn1.setSource("agent_protocol");
        turn1.setTurnId("turn-1");
        turn1.setStatus("COMPLETED");
        turn1.setErrorCode("agui_interrupt");
        turn1.setToolCallCount(1);
        turn1.setToolSummary("[{\"name\":\"ask_user\",\"success\":1,\"failure\":0}]");
        turn1.setPromptTokens(3);
        turn1.setCompletionTokens(4);
        turn1.setTotalTokens(7);
        turn1.setStartedAt(turn1Start);
        turn1.setFinishedAt(turn1Finish);
        agentService.record(turn1);

        Instant turn2Start = Instant.now().minusSeconds(10);
        AgentRunAuditWriteRequest turn2Middleware = agentWrite("run-null-tokens", "key-a", "user-a");
        turn2Middleware.setSource("agent_protocol");
        turn2Middleware.setTurnId("turn-2");
        turn2Middleware.setStatus("COMPLETED");
        turn2Middleware.setToolCallCount(1);
        turn2Middleware.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Middleware.setPromptTokens(null);
        turn2Middleware.setCompletionTokens(null);
        turn2Middleware.setTotalTokens(null);
        turn2Middleware.setStartedAt(turn2Start);
        turn2Middleware.setFinishedAt(Instant.now().minusSeconds(4));
        agentService.record(turn2Middleware);

        AgentRunAuditWriteRequest turn2Terminal = agentWrite("run-null-tokens", "key-a", "user-a");
        turn2Terminal.setSource("agent_protocol");
        turn2Terminal.setTurnId("turn-2");
        turn2Terminal.setStatus("COMPLETED");
        turn2Terminal.setToolCallCount(1);
        turn2Terminal.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Terminal.setPromptTokens(null);
        turn2Terminal.setCompletionTokens(null);
        turn2Terminal.setTotalTokens(null);
        turn2Terminal.setStartedAt(turn2Start);
        turn2Terminal.setFinishedAt(Instant.now());
        agentService.record(turn2Terminal);

        AgentRunAudit row = findAgent("run-null-tokens");
        assertEquals(2, row.getToolCallCount());
        assertEquals(3, row.getPromptTokens());
        assertEquals(4, row.getCompletionTokens());
        assertEquals(7, row.getTotalTokens());
        assertNull(row.getTurnPromptTokens());
        assertNull(row.getTurnCompletionTokens());
        assertNull(row.getTurnTotalTokens());
        assertEquals(turn1Start.toEpochMilli(), row.getStartedAt().toEpochMilli());
    }

    @Test
    void protocolHitlOutOfOrderWritesKeepExactTotals() throws Exception {
        Instant turn1Start = Instant.now().minusSeconds(40);
        Instant turn1Finish = Instant.now().minusSeconds(30);
        Instant turn2Start = Instant.now().minusSeconds(10);
        Instant turn2MiddlewareFinish = Instant.now().minusSeconds(4);
        Instant turn2TerminalFinish = Instant.now();

        AgentRunAuditWriteRequest turn2Terminal = agentWrite("run-ooo", "key-a", "user-a");
        turn2Terminal.setSource("agent_protocol");
        turn2Terminal.setTurnId("turn-2");
        turn2Terminal.setStatus("COMPLETED");
        turn2Terminal.setToolCallCount(1);
        turn2Terminal.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Terminal.setPromptTokens(5);
        turn2Terminal.setCompletionTokens(6);
        turn2Terminal.setTotalTokens(11);
        turn2Terminal.setStartedAt(turn2Start);
        turn2Terminal.setFinishedAt(turn2TerminalFinish);

        AgentRunAuditWriteRequest turn1 = agentWrite("run-ooo", "key-a", "user-a");
        turn1.setSource("agent_protocol");
        turn1.setTurnId("turn-1");
        turn1.setStatus("COMPLETED");
        turn1.setErrorCode("agui_interrupt");
        turn1.setToolCallCount(1);
        turn1.setToolSummary("[{\"name\":\"ask_user\",\"success\":1,\"failure\":0}]");
        turn1.setPromptTokens(3);
        turn1.setCompletionTokens(4);
        turn1.setTotalTokens(7);
        turn1.setStartedAt(turn1Start);
        turn1.setFinishedAt(turn1Finish);

        AgentRunAuditWriteRequest turn2Middleware = agentWrite("run-ooo", "key-a", "user-a");
        turn2Middleware.setSource("agent_protocol");
        turn2Middleware.setTurnId("turn-2");
        turn2Middleware.setStatus("COMPLETED");
        turn2Middleware.setToolCallCount(1);
        turn2Middleware.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        turn2Middleware.setPromptTokens(5);
        turn2Middleware.setCompletionTokens(6);
        turn2Middleware.setTotalTokens(11);
        turn2Middleware.setStartedAt(turn2Start);
        turn2Middleware.setFinishedAt(turn2MiddlewareFinish);

        agentService.record(turn2Terminal);
        agentService.record(turn1);
        agentService.record(turn2Middleware);
        agentService.record(turn1);

        AgentRunAudit row = findAgent("run-ooo");
        assertEquals(turn1Start.toEpochMilli(), row.getStartedAt().toEpochMilli());
        assertEquals(2, row.getToolCallCount());
        assertTrue(row.getToolSummary().contains("ask_user"));
        assertTrue(row.getToolSummary().contains("search"));
        assertEquals(18, row.getTotalTokens());
        assertEquals("COMPLETED", row.getStatus());
        assertNull(row.getErrorCode());
    }

    @Test
    void resumeClearsInterruptAndKeepsStartedAtAndTools() throws Exception {
        Instant started = Instant.now().minusSeconds(30);
        Instant firstFinish = Instant.now().minusSeconds(20);
        AgentRunAuditWriteRequest first = agentWrite("run-hitl", "key-a", "user-a");
        first.setStatus("COMPLETED");
        first.setErrorCode("agui_interrupt");
        first.setToolCallCount(1);
        first.setToolSummary("[{\"name\":\"ask_user\",\"success\":1,\"failure\":0}]");
        first.setPromptTokens(3);
        first.setCompletionTokens(4);
        first.setTotalTokens(7);
        first.setStartedAt(started);
        first.setFinishedAt(firstFinish);
        first.setTurnId("turn-1");
        agentService.recordAsync(first);
        waitForAgent("run-hitl");

        AgentRunAuditWriteRequest resume = agentWrite("run-hitl", "key-a", "user-a");
        resume.setTurnId("turn-2");
        resume.setStatus("COMPLETED");
        resume.setErrorCode(null);
        resume.setToolCallCount(1);
        resume.setToolSummary("[{\"name\":\"search\",\"success\":1,\"failure\":0}]");
        resume.setPromptTokens(5);
        resume.setCompletionTokens(6);
        resume.setTotalTokens(11);
        resume.setStartedAt(Instant.now().minusSeconds(5));
        resume.setFinishedAt(Instant.now());
        agentService.recordAsync(resume);
        waitForAgentStatus("run-hitl", "COMPLETED", null);

        AgentRunAudit row = findAgent("run-hitl");
        assertNull(row.getErrorCode());
        assertEquals(started.toEpochMilli(), row.getStartedAt().toEpochMilli());
        assertEquals(2, row.getToolCallCount());
        assertTrue(row.getToolSummary().contains("ask_user"));
        assertTrue(row.getToolSummary().contains("search"));
        assertEquals(18, row.getTotalTokens());
    }

    @Test
    void emptyTerminalSnapshotDoesNotWipeMiddlewareMetadata() throws Exception {
        Instant started = Instant.now().minusSeconds(10);
        AgentRunAuditWriteRequest middleware = agentWrite("run-proto", "key-a", "user-a");
        middleware.setStatus("COMPLETED");
        middleware.setToolCallCount(3);
        middleware.setToolSummary("[{\"name\":\"lookup\",\"success\":3,\"failure\":0}]");
        middleware.setTotalTokens(9);
        middleware.setPromptTokens(4);
        middleware.setCompletionTokens(5);
        middleware.setStartedAt(started);
        middleware.setFinishedAt(Instant.now().minusSeconds(2));
        middleware.setTurnId("turn-1");
        agentService.recordAsync(middleware);
        waitForAgent("run-proto");

        AgentRunAuditWriteRequest terminal = agentWrite("run-proto", "key-a", "user-a");
        terminal.setTurnId("turn-1");
        terminal.setStatus("COMPLETED");
        terminal.setToolCallCount(0);
        terminal.setToolSummary("[]");
        terminal.setStartedAt(started);
        terminal.setFinishedAt(Instant.now().plusSeconds(1));
        agentService.recordAsync(terminal);
        Thread.sleep(250);

        AgentRunAudit row = findAgent("run-proto");
        assertEquals(3, row.getToolCallCount());
        assertTrue(row.getToolSummary().contains("lookup"));
        assertEquals(9, row.getTotalTokens());
        assertEquals(started.toEpochMilli(), row.getStartedAt().toEpochMilli());
    }

    @Test
    void staleWriteDoesNotRestoreOlderStatus() throws Exception {
        AgentRunAuditWriteRequest terminal = agentWrite("run-order", "key-a", "user-a");
        terminal.setStatus("COMPLETED");
        terminal.setFinishedAt(Instant.now());
        terminal.setStartedAt(Instant.now().minusSeconds(3));
        terminal.setTurnId("turn-2");
        agentService.recordAsync(terminal);
        waitForAgent("run-order");

        AgentRunAuditWriteRequest stale = agentWrite("run-order", "key-a", "user-a");
        stale.setTurnId("turn-1");
        stale.setStatus("CANCELED");
        stale.setErrorCode("cancelled");
        stale.setFinishedAt(Instant.now().minusSeconds(5));
        stale.setStartedAt(Instant.now().minusSeconds(8));
        agentService.recordAsync(stale);
        Thread.sleep(200);

        AgentRunAudit row = findAgent("run-order");
        assertEquals("COMPLETED", row.getStatus());
        assertNull(row.getErrorCode());
    }

    @Test
    void toolNameContainingPromptKeepsSummary() throws Exception {
        AgentRunAuditWriteRequest request = agentWrite("run-tool", "key-a", "user-a");
        request.setStatus("COMPLETED");
        request.setToolCallCount(1);
        request.setToolSummary(
                "[{\"name\":\"read_prompt_output_arguments\",\"success\":1,\"failure\":0,\"arguments\":\"secret\"}]");
        agentService.recordAsync(request);
        waitForAgent("run-tool");

        AgentRunAudit row = findAgent("run-tool");
        assertTrue(row.getToolSummary().contains("read_prompt_output_arguments"));
        assertFalse(row.getToolSummary().contains("secret"));
        assertFalse(row.getToolSummary().contains("\"arguments\""));
    }

    @Test
    void writeFailureDoesNotThrow() {
        GatewayUsageLogMapper broken = org.mockito.Mockito.mock(GatewayUsageLogMapper.class);
        org.mockito.Mockito.doThrow(new RuntimeException("db down"))
                .when(broken)
                .insert(org.mockito.ArgumentMatchers.any(GatewayUsageLog.class));
        GatewayUsageLogServiceImpl service = new GatewayUsageLogServiceImpl(broken, executors);
        GatewayUsageWriteRequest request = new GatewayUsageWriteRequest();
        request.setRequestId("req-fail");
        request.setEndpoint(UsageAuditConstants.ENDPOINT_CHAT);
        request.setStatus(UsageAuditConstants.STATUS_SUCCESS);
        service.recordAsync(request);
    }

    private AgentRunAuditWriteRequest agentWrite(String runId, String apiKeyId, String userId) {
        AgentRunAuditWriteRequest request = new AgentRunAuditWriteRequest();
        request.setRunId(runId);
        request.setSessionId("s");
        request.setSource("agui");
        request.setAgentId("demo");
        request.setApiKeyId(apiKeyId);
        request.setEndUserId(userId);
        request.setStatus("COMPLETED");
        request.setStartedAt(Instant.now().minusSeconds(1));
        request.setFinishedAt(Instant.now());
        request.setTurnId("turn-default");
        return request;
    }

    private void waitForAgentTools(String runId, int toolCallCount) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            AgentRunAudit row = findAgent(runId);
            if (row != null && row.getToolCallCount() != null && row.getToolCallCount() == toolCallCount) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("agent audit tools not updated: " + runId);
    }

    private void waitForAgent(String runId) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            if (findAgent(runId) != null) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("agent audit row not persisted: " + runId);
    }

    private void waitForAgentStatus(String runId, String status, String errorCode) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            AgentRunAudit row = findAgent(runId);
            if (row != null && status.equals(row.getStatus()) && java.util.Objects.equals(errorCode, row.getErrorCode())) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("agent audit status not updated: " + runId);
    }

    private AgentRunAudit findAgent(String runId) {
        for (AgentRunAudit row : agentMapper.selectList(null)) {
            if (runId.equals(row.getRunId())) {
                return row;
            }
        }
        return null;
    }

    private void waitForGateway(String requestId) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            List<GatewayUsageLog> rows = gatewayMapper.selectList(null);
            for (GatewayUsageLog row : rows) {
                if (requestId.equals(row.getRequestId())) {
                    return;
                }
            }
            Thread.sleep(20);
        }
        throw new AssertionError("usage row not persisted: " + requestId);
    }

    private void insertGateway(String requestId, Instant createdAt) {
        insertGatewayAt(requestId, createdAt);
    }

    private void insertGatewayAt(String requestId, Instant createdAt) {
        GatewayUsageLog row = new GatewayUsageLog();
        row.setRequestId(requestId);
        row.setApiKeyName("proj");
        row.setEndpoint("chat");
        row.setStream(false);
        row.setStatus("SUCCESS");
        row.setCreatedAt(createdAt);
        row.setUpdatedAt(createdAt);
        gatewayMapper.insert(row);
    }

    private void insertAgent(String runId, String userId, Instant startedAt) {
        AgentRunAudit row = new AgentRunAudit();
        row.setRunId(runId);
        row.setSessionId("s");
        row.setSource("console");
        row.setAgentId("vast-cortex");
        row.setUserId(userId);
        row.setStatus("COMPLETED");
        row.setToolCallCount(0);
        row.setToolSummary("[]");
        row.setStartedAt(startedAt);
        row.setFinishedAt(startedAt);
        row.setCreatedAt(startedAt);
        row.setUpdatedAt(startedAt);
        agentMapper.insert(row);
    }
}
