package cn.com.vastbase.vastcortex.agent.typehandler;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Types;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentDefinitionConfigTypeHandlerTest {

    private final AgentDefinitionConfigTypeHandler handler = new AgentDefinitionConfigTypeHandler();

    @Test
    void roundTripUsesCamelCaseAndDefaults() throws Exception {
        AgentDefinitionConfig config = AgentDefinitionConfig.of(
                "hi", "", true, List.of("ignored"), List.of(" db-sandbox ", "db-sandbox"));
        PreparedStatement ps = mock(PreparedStatement.class);
        handler.setNonNullParameter(ps, 1, config, null);
        org.mockito.ArgumentCaptor<String> json = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(ps).setObject(eq(1), json.capture(), eq(Types.OTHER));

        String stored = json.getValue();
        assertTrue(stored.contains("\"systemPrompt\":\"hi\""));
        assertTrue(stored.contains("\"allSkills\":true"));
        assertTrue(stored.contains("\"skills\":[]"));
        assertTrue(stored.contains("\"mcps\":[\"db-sandbox\"]"));

        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("config_json")).thenReturn(stored);
        AgentDefinitionConfig back = handler.getNullableResult(rs, "config_json");
        assertEquals("hi", back.systemPrompt());
        assertTrue(back.allSkills());
        assertEquals(List.of(), back.skills());
        assertEquals(List.of("db-sandbox"), back.mcps());
    }

    @Test
    void missingAllSkillsMeansAllAndNullListsAreEmpty() {
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read("{\"systemPrompt\":\"p\"}");
        assertEquals("p", config.systemPrompt());
        assertTrue(config.allSkills());
        assertEquals(List.of(), config.skills());
        assertEquals(List.of(), config.mcps());
        assertEquals(BuiltinToolCatalog.readOnlyDefaults(), config.builtins());
        assertEquals(false, config.shell());
        assertTrue(config.knowledges().isEmpty());
        assertEquals(AgentDefinitionConstants.RUNTIME_MAX_ITERS_DEFAULT, config.runtime().maxIters());
        assertEquals(
                AgentDefinitionConstants.RUNTIME_MODEL_RETRY_COUNT_DEFAULT,
                config.runtime().modelRetryCount());
        assertTrue(config.runtime().compaction().enabled());
        assertEquals(
                AgentDefinitionConstants.RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT,
                config.runtime().compaction().triggerTokens());
        assertTrue(config.runtime().toolResultEviction().enabled());
        assertEquals(
                AgentDefinitionConstants.RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT,
                config.runtime().toolResultEviction().maxResultChars());
        assertEquals("LOCAL", config.sandbox().mode());
        assertEquals("", config.sandbox().image());
        assertEquals("USER", config.sandbox().isolationScope());

        AgentDefinitionConfig nulled = AgentDefinitionConfigTypeHandler.read(
                "{\"systemPrompt\":null,\"modelId\":null,\"allSkills\":null,"
                        + "\"skills\":null,\"mcps\":null,\"knowledges\":null,\"runtime\":null}");
        assertEquals("", nulled.systemPrompt());
        assertTrue(nulled.allSkills());
        assertEquals(List.of(), nulled.skills());
        assertEquals(List.of(), nulled.mcps());
        assertEquals(BuiltinToolCatalog.readOnlyDefaults(), nulled.builtins());
        assertEquals(false, nulled.shell());
        assertTrue(nulled.knowledges().isEmpty());
        assertEquals(AgentDefinitionConstants.RUNTIME_MAX_ITERS_DEFAULT, nulled.runtime().maxIters());
    }

    @Test
    void explicitRuntimeRoundTrip() {
        String json =
                "{\"runtime\":{\"maxIters\":42,\"modelRetryCount\":5,"
                        + "\"compaction\":{\"enabled\":false,\"triggerTokens\":12000,"
                        + "\"triggerMessages\":0,\"keepMessages\":8},"
                        + "\"toolResultEviction\":{\"enabled\":true,\"maxResultChars\":9000}}}";
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read(json);
        assertEquals(42, config.runtime().maxIters());
        assertEquals(5, config.runtime().modelRetryCount());
        assertEquals(6, config.runtime().modelMaxAttempts());
        assertFalse(config.runtime().compaction().enabled());
        assertEquals(12_000, config.runtime().compaction().triggerTokens());
        assertEquals(0, config.runtime().compaction().triggerMessages());
        assertEquals(8, config.runtime().compaction().keepMessages());
        assertTrue(config.runtime().toolResultEviction().enabled());
        assertEquals(9_000, config.runtime().toolResultEviction().maxResultChars());
    }

    @Test
    void runtimeUnknownFieldRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"runtime\":{\"maxIters\":10,\"bogus\":true}}"));
    }

    @Test
    void runtimeOutOfRangeRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"runtime\":{\"maxIters\":0}}"));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"runtime\":{\"modelRetryCount\":10}}"));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"runtime\":{\"compaction\":{\"triggerTokens\":100}}}"));
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"runtime\":{\"toolResultEviction\":{\"maxResultChars\":1000}}}"));
    }

    @Test
    void runtimeDynamicTriggerTokensZeroAccepted() {
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read(
                "{\"runtime\":{\"compaction\":{\"triggerTokens\":0}}}");
        assertEquals(0, config.runtime().compaction().triggerTokens());
    }

    @Test
    void knowledgesAllStringRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"knowledges\":{\"local\":\"all\"}}"));
    }

    @Test
    void explicitKnowledgesRoundTrip() {
        String json =
                "{\"knowledges\":{\"local\":[\"manual\"],\"remote\":[{\"connectionId\":\"rk1\","
                        + "\"datasets\":[{\"id\":\"d1\",\"name\":\"Demo\"}]}]}}";
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read(json);
        assertEquals(List.of("manual"), config.knowledges().local());
        assertEquals(1, config.knowledges().remote().size());
        assertEquals("rk1", config.knowledges().remote().get(0).connectionId());
        assertEquals("d1", config.knowledges().remote().get(0).datasets().get(0).id());
    }

    @Test
    void knowledgesUnknownFieldRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"knowledges\":{\"bogus\":true}}"));
    }

    @Test
    void knowledgesLocalOverLimitRejected() {
        StringBuilder json = new StringBuilder("{\"knowledges\":{\"local\":[");
        for (int i = 0; i < AgentDefinitionConstants.KNOWLEDGES_LOCAL_MAX_ITEMS + 1; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("\"c").append(i).append('"');
        }
        json.append("]}}");
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(json.toString()));
    }

    @Test
    void preloadSkillsRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"preload_skills\":[]}"));
    }

    @Test
    void knowledgesDuplicateRemoteRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"knowledges\":{\"remote\":["
                                + "{\"connectionId\":\"rk1\",\"datasets\":[{\"id\":\"d1\",\"name\":\"A\"}]},"
                                + "{\"connectionId\":\"rk1\",\"datasets\":[{\"id\":\"d2\",\"name\":\"B\"}]}"
                                + "]}}"));
    }

    @Test
    void explicitEmptyBuiltinsStayEmpty() {
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read("{\"builtins\":[]}");
        assertEquals(List.of(), config.builtins());
        assertEquals(false, config.shell());
    }

    @Test
    void executeInBuiltinsRejectedOnRead() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(
                        "{\"builtins\":[\"read_file\",\"execute\"]}"));
    }

    @Test
    void apiStyleExecuteInBuiltinsRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfig.of(
                        "p", "", true, List.of(), List.of(), List.of("read_file", "execute")));
    }

    @Test
    void unknownBuiltinRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"builtins\":[\"convert_ddl\"]}"));
    }

    @Test
    void explicitSkillListIsKept() {
        AgentDefinitionConfig config = AgentDefinitionConfigTypeHandler.read(
                "{\"allSkills\":false,\"skills\":[\" knowledge-qa \",\"knowledge-qa\"]}");
        assertEquals(false, config.allSkills());
        assertEquals(List.of("knowledge-qa"), config.skills());
    }

    @Test
    void blankColumnIsNull() throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString("config_json")).thenReturn("  ");
        assertNull(handler.getNullableResult(rs, "config_json"));
    }

    @Test
    void unknownFieldRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"tools\":[]}"));
    }

    @Test
    void mcpsStringRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"mcps\":\"all\"}"));
    }

    @Test
    void blankMcpNameRejected() {
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read("{\"mcps\":[\" \"]}"));
    }

    @Test
    void mcpCountCapped() {
        StringBuilder json = new StringBuilder("{\"mcps\":[");
        int extra = AgentDefinitionConstants.MCPS_MAX_ITEMS + 1;
        for (int i = 0; i < extra; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("\"mcp-").append(i).append('"');
        }
        json.append("]}");
        String body = json.toString();
        assertThrows(
                VastCortexBadRequestException.class,
                () -> AgentDefinitionConfigTypeHandler.read(body));
    }
}
