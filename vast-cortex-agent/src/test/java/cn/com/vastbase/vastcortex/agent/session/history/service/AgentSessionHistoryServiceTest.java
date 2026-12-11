package cn.com.vastbase.vastcortex.agent.session.history.service;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.KnowledgeContextResolver;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMessageRecord;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMessage;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentSessionSource;
import cn.com.vastbase.vastcortex.agent.session.history.model.AgentToolStepSnapshot;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.sse.AgentSessionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexConflictException;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMessageMapper;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMetaMapper;
import cn.com.vastbase.vastcortex.agent.session.history.service.impl.AgentSessionHistoryServiceImpl;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentSessionHistoryServiceTest {

    private static final String TENANT = "default";
    private static final String USER = "user-a";
    private static final String SESSION = "s1";

    /**
     * 已有会话的后续轮次与本轮写入在同一事务里。PostgreSQL 上失败的 INSERT 会中止整个事务；
     * H2 不会，本测试锁「后续轮次仍能更新 modelId 且不覆盖 title」这条契约。
     */
    @Test
    void beginTurnOnExistingSessionContinuesInsideSameTransaction() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);
        service.beginTurn(TENANT, USER, SESSION, "first-title", "knowledge_qa", null);

        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        tx.executeWithoutResult(status ->
                service.beginTurn(TENANT, USER, SESSION, "second-title", "knowledge_qa", "mdl-2"));

        assertEquals("mdl-2", service.getModelId(TENANT, USER, SESSION));
        List<AgentSessionMetaRecord> sessions = service.listSessions(TENANT, USER, 10);
        assertEquals(1, sessions.size());
        assertEquals("first-title", sessions.get(0).title());
    }

    @Test
    void beginTurnRollsBackSessionWhenUserMessageInsertFails() {
        DataSource ds = newDriverDataSource();
        // 直连 new 无 Spring 代理，@Transactional 不生效：以 TransactionTemplate 显式复现生产事务边界
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        AgentProperties properties = new AgentProperties();
        // 失败注入点：user 消息写入抛错（原匿名子类覆写的等价物），meta 侧走真库验证回滚
        AgentSessionMessageMapper failingMessageMapper = mock(AgentSessionMessageMapper.class);
        when(failingMessageMapper.insert(any(cn.com.vastbase.vastcortex.agent.session.history.entity.AgentSessionMessage.class))).thenThrow(new IllegalStateException("message insert failed"));
        AgentSessionHistoryService service = newService(ds, properties, failingMessageMapper);

        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(
                status -> service.beginTurn(TENANT, USER, SESSION, "hello", "knowledge_qa", null)));
        assertFalse(service.existsSession(TENANT, USER, SESSION));
    }

    @Test
    void deleteSessionRollsBackWhenAgentStateDeleteFails() {
        DataSource ds = newDriverDataSource();
        AgentProperties properties = new AgentProperties();
        // 失败注入点：AgentScope 表名指向不存在的表（保留 JdbcTemplate 钩子按配置拼表名）
        properties.setSessionTableName("no_such_agent_state_table");
        AgentSessionHistoryService service = newService(ds, properties, null);
        service.beginTurn(TENANT, USER, SESSION, "t", "knowledge_qa", null);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));

        assertThrows(Exception.class, () -> tx.executeWithoutResult(
                status -> service.deleteSession(TENANT, USER, SESSION)));
        assertTrue(service.existsSession(TENANT, USER, SESSION));
    }

    @Test
    void updatePinnedAllowsAlreadyPinnedWhenAtLimit() {
        DataSource ds = newDriverDataSource();
        AgentProperties properties = new AgentProperties();
        AgentSessionHistoryService service = newService(ds, properties, null);
        int max = properties.getSessionHistory().getPinnedMaxPerUser();
        for (int i = 1; i <= max; i++) {
            String sid = "s" + i;
            service.beginTurn(TENANT, USER, sid, "t", "knowledge_qa", null);
            assertTrue(service.updatePinned(TENANT, USER, sid, true));
        }
        // 已置顶的再 pin 不受限额约束
        assertTrue(service.updatePinned(TENANT, USER, "s1", true));
        service.beginTurn(TENANT, USER, "s-extra", "t", "knowledge_qa", null);
        assertThrows(
                AgentSessionHistoryService.PinnedLimitExceededException.class,
                () -> service.updatePinned(TENANT, USER, "s-extra", true));
    }

    @Test
    void listMessagesReturnsNullWhenSessionMissing() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);
        assertNull(service.listMessages(TENANT, USER, "missing", 10));
    }

    @Test
    void listSessionsBySourceIsolatesPublicFromConsole() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);
        service.beginTurn(TENANT, USER, "console-1", "c", null, null, AgentSessionSource.CONSOLE);
        service.beginTurn(TENANT, USER, "agui-1", "a", null, null, AgentSessionSource.AGUI);

        List<AgentSessionMetaRecord> console = service.listSessions(TENANT, USER, 10);
        assertEquals(1, console.size());
        assertEquals("console-1", console.get(0).sessionId());
        assertEquals(AgentSessionSource.CONSOLE, console.get(0).source());

        List<AgentSessionMetaRecord> agui =
                service.listSessionsBySource(TENANT, USER, AgentSessionSource.AGUI, 10);
        assertEquals(1, agui.size());
        assertEquals("agui-1", agui.get(0).sessionId());
        assertEquals(AgentSessionSource.AGUI, agui.get(0).source());

        assertNull(service.listMessages(TENANT, USER, "agui-1", 10));
        assertEquals(1, service.listMessagesBySource(
                TENANT, USER, "agui-1", AgentSessionSource.AGUI, 10).size());
    }

    @Test
    void beginTurnRejectsCrossSourceSessionIdReuse() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);
        service.beginTurn(TENANT, USER, "t1", "protocol", null, null, AgentSessionSource.AGENT_PROTOCOL);

        VastCortexConflictException error = assertThrows(
                VastCortexConflictException.class,
                () -> service.beginTurn(
                        TENANT, USER, "t1", "agui", null, null, AgentSessionSource.AGUI));
        assertTrue(error.getMessage().contains("agent_protocol"));
        assertNull(service.listMessagesBySource(
                TENANT, USER, "t1", AgentSessionSource.AGUI, 10));
    }

    @Test
    void finishTurnWithBlankContentKeepsUserPreview() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);

        service.beginTurn(TENANT, USER, SESSION, "如何配置 pgvector", "knowledge_qa", null);
        service.finishTurn(
                TENANT, USER, SESSION, "", null, List.of(), "knowledge_qa", null,
                FinishReason.ERROR, "auth_failed", "invalid key");

        List<AgentSessionMetaRecord> sessions = service.listSessions(TENANT, USER, 10);
        assertFalse(sessions.isEmpty());
        assertEquals("如何配置 pgvector", sessions.get(0).preview());
    }

    @Test
    void subsequentFinishTurnResolvesPriorAsking() {
        DataSource ds = newDriverDataSource();
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), null);
        service.beginTurn(TENANT, USER, SESSION, "run sql", null, null);
        service.finishTurn(
                TENANT,
                USER,
                SESSION,
                "请确认",
                null,
                List.of(new AgentToolStepSnapshot("execute_sql", "", false)),
                null,
                null,
                FinishReason.ASKING,
                AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE,
                "[{\"id\":\"c1\",\"interruptId\":\"i1\",\"name\":\"execute_sql\",\"input\":{}}]");

        service.finishResumeTurn(
                TENANT,
                USER,
                SESSION,
                "已执行",
                null,
                List.of(new AgentToolStepSnapshot("execute_sql", "ok", true)),
                null,
                null,
                FinishReason.DONE,
                null,
                null);

        List<AgentSessionMessageRecord> messages = service.listMessages(TENANT, USER, SESSION, 10);
        // resume 回填原气泡：user + 一条 assistant
        assertEquals(2, messages.size());
        AgentSessionMessageRecord merged = messages.get(1);
        assertTrue(merged.content().contains("请确认"));
        assertTrue(merged.content().contains("已执行"));
        assertEquals(FinishReason.DONE.wireValue(), merged.finishReason());
        assertNull(merged.errorCode());
        assertNull(merged.errorMessage());
        assertEquals(1, merged.toolSteps().size());
        assertTrue(merged.toolSteps().get(0).completed());
        assertEquals("ok", merged.toolSteps().get(0).detail());
    }

    @Test
    void listMessagesHealsSupersededAskingInWindow() {
        DataSource ds = newDriverDataSource();
        AgentSessionMessageMapper messageMapper =
                MybatisH2Support.mapper(ds, AgentSessionMessageMapper.class);
        AgentSessionHistoryService service = newService(ds, new AgentProperties(), messageMapper);
        String dirty = "s-dirty";
        service.beginTurn(TENANT, USER, dirty, "q", null, null);
        service.finishTurn(
                TENANT,
                USER,
                dirty,
                "请确认",
                null,
                List.of(new AgentToolStepSnapshot("execute_sql", "", false)),
                null,
                null,
                FinishReason.ASKING,
                AgentSessionConstants.HITL_INTERRUPT_ERROR_CODE,
                "[{\"id\":\"c1\",\"interruptId\":\"i1\",\"name\":\"execute_sql\",\"input\":{}}]");
        // 绕过 finishTurn：直接插后续 DONE，留下未收口的 ASKING 脏行
        AgentSessionMessage later = new AgentSessionMessage();
        later.setTenantId(TENANT);
        later.setUserId(USER);
        later.setSessionId(dirty);
        later.setRole("assistant");
        later.setContent("已执行");
        later.setToolSteps(List.of());
        later.setFinishReason(FinishReason.DONE.wireValue());
        messageMapper.insert(later);

        List<AgentSessionMessageRecord> rows = service.listMessages(TENANT, USER, dirty, 10);
        assertEquals(3, rows.size());
        assertEquals(FinishReason.DONE.wireValue(), rows.get(1).finishReason());
        assertNull(rows.get(1).errorCode());
        assertNull(rows.get(1).errorMessage());
        assertEquals(FinishReason.DONE.wireValue(), rows.get(2).finishReason());
    }

    private static AgentSessionHistoryService newService(
            DataSource ds, AgentProperties properties, AgentSessionMessageMapper messageMapperOverride) {
        RuntimeContextAssembler assembler = new RuntimeContextAssembler(
                properties, new KnowledgeContextResolver(properties, new RagProperties()));
        AgentSessionMessageMapper messageMapper = messageMapperOverride != null
                ? messageMapperOverride
                : MybatisH2Support.mapper(ds, AgentSessionMessageMapper.class);
        return new AgentSessionHistoryServiceImpl(
                MybatisH2Support.mapper(ds, AgentSessionMetaMapper.class),
                messageMapper,
                ds,
                assembler,
                properties);
    }

    private static DataSource newDriverDataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:agent_hist_svc_" + System.nanoTime()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;CASE_INSENSITIVE_IDENTIFIERS=TRUE"
                + ";INIT=RUNSCRIPT FROM 'classpath:h2-agentscope-init.sql'");
        ds.setUsername("sa");
        ds.setPassword("");
        return ds;
    }
}
