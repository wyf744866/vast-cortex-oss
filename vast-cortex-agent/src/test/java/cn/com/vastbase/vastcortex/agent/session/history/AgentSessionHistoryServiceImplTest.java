package cn.com.vastbase.vastcortex.agent.session.history;

import cn.com.vastbase.vastcortex.MybatisH2Support;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.KnowledgeContextResolver;
import cn.com.vastbase.vastcortex.agent.context.RuntimeContextAssembler;
import cn.com.vastbase.vastcortex.agent.session.history.dto.AgentSessionMetaRecord;
import cn.com.vastbase.vastcortex.agent.session.history.model.FinishReason;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMessageMapper;
import cn.com.vastbase.vastcortex.agent.session.history.mapper.AgentSessionMetaMapper;
import cn.com.vastbase.vastcortex.agent.session.history.service.AgentSessionHistoryService;
import cn.com.vastbase.vastcortex.agent.session.history.service.impl.AgentSessionHistoryServiceImpl;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话历史持久化行为（原 AgentSessionHistoryRepositoryTest 随迁：幂等插入、级联删除、隔离、
 * 顺序、trim / retention——全部经 Service 公有 API 驱动真 H2 + 真 Mapper）。
 */
class AgentSessionHistoryServiceImplTest {

    private static final String TENANT = "default";
    private static final String USER_A = "user-a";
    private static final String USER_B = "user-b";

    private AgentSessionHistoryService service;
    private JdbcTemplate jdbc;
    private AgentProperties properties;

    @BeforeEach
    void setUp() {
        DataSource ds = newDriverManagerDataSource();
        jdbc = new JdbcTemplate(ds);
        properties = new AgentProperties();
        service = newService(ds, properties);
    }

    @Test
    void beginTurnIsIdempotentAndDoesNotOverwriteTitle() {
        service.beginTurn(TENANT, USER_A, "s1", "auto-title", "knowledge_qa", null);
        service.beginTurn(TENANT, USER_A, "s1", "other-title", "knowledge_qa", null);
        List<AgentSessionMetaRecord> list = service.listSessions(TENANT, USER_A, 10);
        assertEquals(1, list.size());
        assertEquals("auto-title", list.get(0).title());
    }

    @Test
    void cascadeDeleteRemovesMessages() {
        service.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        service.finishTurn(TENANT, USER_A, "s1", "done", null, List.of(), "knowledge_qa", null,
                FinishReason.DONE, null, null);
        assertNotNull(service.listMessages(TENANT, USER_A, "s1", 10));

        assertTrue(service.deleteSession(TENANT, USER_A, "s1"));
        assertNull(service.listMessages(TENANT, USER_A, "s1", 10));
    }

    @Test
    void isolationPreventsCrossUserRead() {
        service.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);

        assertNull(service.listMessages(TENANT, USER_B, "s1", 10));
        assertFalse(service.existsSession(TENANT, USER_B, "s1"));
        assertTrue(service.existsSession(TENANT, USER_A, "s1"));
    }

    @Test
    void listMessagesReturnsChronologicalOrder() {
        service.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        for (int i = 1; i <= 3; i++) {
            service.finishTurn(TENANT, USER_A, "s1", "turn-" + i, null, List.of(), "knowledge_qa", null,
                    FinishReason.DONE, null, null);
        }
        var messages = service.listMessages(TENANT, USER_A, "s1", 10);
        assertEquals(4, messages.size());
        assertEquals("user", messages.get(0).role());
        assertEquals("turn-1", messages.get(1).content());
        assertEquals("turn-3", messages.get(3).content());
    }

    @Test
    void updateTitleKeepsPreviewAndSession() {
        service.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        assertTrue(service.updateTitle(TENANT, USER_A, "s1", "renamed"));
        assertEquals("renamed", service.listSessions(TENANT, USER_A, 10).get(0).title());
    }

    @Test
    void retentionEvictsOldestUnpinnedAndSkipsPinned() {
        properties.getSessionHistory().setRetentionMaxPerUser(2);
        DataSource ds2 = newDriverManagerDataSource();
        AgentSessionHistoryService eviction = newService(ds2, properties);
        eviction.beginTurn(TENANT, USER_A, "s1", "oldest", "knowledge_qa", null);
        eviction.beginTurn(TENANT, USER_A, "s2", "mid", "knowledge_qa", null);
        assertTrue(eviction.updatePinned(TENANT, USER_A, "s1", true));
        eviction.beginTurn(TENANT, USER_A, "s3", "newest", "knowledge_qa", null);

        List<AgentSessionMetaRecord> left = eviction.listSessions(TENANT, USER_A, 10);
        assertEquals(2, left.size());
        assertFalse(eviction.existsSession(TENANT, USER_A, "s2"));
        assertTrue(eviction.existsSession(TENANT, USER_A, "s1"));
    }

    @Test
    void trimKeepsNewestMessagesOnly() {
        properties.getSessionHistory().setMessageRetentionMaxPerSession(2);
        DataSource ds2 = newDriverManagerDataSource();
        AgentSessionHistoryService trimming = newService(ds2, properties);
        trimming.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        for (int i = 1; i <= 4; i++) {
            trimming.finishTurn(TENANT, USER_A, "s1", "turn-" + i, null, List.of(), "knowledge_qa",
                    null, FinishReason.DONE, null, null);
        }
        var messages = trimming.listMessages(TENANT, USER_A, "s1", 10);
        assertEquals(2, messages.size());
        assertEquals("turn-4", messages.get(1).content());
    }

    @Test
    void deleteSessionAlsoClearsAgentStateRows() {
        service.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        // 必须与 PostgresAgentStateStore.slotId 同形（userId:tenant__clientSessionId）
        RuntimeContextAssembler assembler = new RuntimeContextAssembler(
                properties, new KnowledgeContextResolver(properties, new RagProperties()));
        String slotId = assembler.composeAgentStateSlotId(TENANT, USER_A, "s1");
        assertEquals(USER_A + ":" + TENANT + "__s1", slotId);
        jdbc.update(
                "INSERT INTO vast_cortex.vc_sessions (session_id, state_key) VALUES (?, 'mem')", slotId);
        Integer before = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vast_cortex.vc_sessions WHERE session_id = ?", Integer.class, slotId);
        assertEquals(1, before);

        assertTrue(service.deleteSession(TENANT, USER_A, "s1"));
        Integer after = jdbc.queryForObject(
                "SELECT COUNT(*) FROM vast_cortex.vc_sessions WHERE session_id = ?", Integer.class, slotId);
        assertEquals(0, after);
    }

    @Test
    void retentionZeroMeansNoEviction() {
        properties.getSessionHistory().setRetentionMaxPerUser(0);
        DataSource ds2 = newDriverManagerDataSource();
        AgentSessionHistoryService noEvict = newService(ds2, properties);
        noEvict.beginTurn(TENANT, USER_A, "s1", "t", "knowledge_qa", null);
        noEvict.beginTurn(TENANT, USER_A, "s2", "t", "knowledge_qa", null);
        assertEquals(2, noEvict.listSessions(TENANT, USER_A, 10).size());
    }

    private static AgentSessionHistoryService newService(DataSource ds, AgentProperties properties) {
        RuntimeContextAssembler assembler = new RuntimeContextAssembler(
                properties, new KnowledgeContextResolver(properties, new RagProperties()));
        return new AgentSessionHistoryServiceImpl(
                MybatisH2Support.mapper(ds, AgentSessionMetaMapper.class),
                MybatisH2Support.mapper(ds, AgentSessionMessageMapper.class),
                ds,
                assembler,
                properties);
    }

    private static DataSource newDriverManagerDataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:agent_hist_" + System.nanoTime()
                + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1;CASE_INSENSITIVE_IDENTIFIERS=TRUE"
                + ";INIT=RUNSCRIPT FROM 'classpath:h2-agentscope-init.sql'");
        ds.setUsername("sa");
        ds.setPassword("");
        return ds;
    }
}
