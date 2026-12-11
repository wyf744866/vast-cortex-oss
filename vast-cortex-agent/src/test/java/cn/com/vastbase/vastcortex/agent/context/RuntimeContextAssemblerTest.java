package cn.com.vastbase.vastcortex.agent.context;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.rag.config.RagProperties;
import io.agentscope.core.agent.RuntimeContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeContextAssemblerTest {

    private static RuntimeContextAssembler newAssembler() {
        return new RuntimeContextAssembler(new AgentProperties(), new KnowledgeContextResolver(
                new AgentProperties(), new RagProperties()));
    }

    @Test
    void requiresUserAndSessionAndNamespacesTenant() {
        RuntimeContextAssembler assembler = newAssembler();
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("t", "", "s1"));
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("t", "u1", " "));

        RuntimeContext ctx = assembler.assemble("tenant-a", "user-1", "sess-1");
        assertEquals("user-1", ctx.getUserId());
        assertEquals("tenant-a" + RuntimeContextAssembler.SESSION_KEY_SEPARATOR + "sess-1",
                ctx.getSessionId());
        assertFalse(ctx.getSessionId().contains(":"));
        assertEquals("tenant-a", assembler.tenantIdOf(ctx));
        assertEquals("sess-1", ctx.get(RuntimeContextAssembler.EXTRA_CLIENT_SESSION_ID));
    }

    @Test
    void composedSessionKeyIsWindowsFilenameSafe() {
        RuntimeContextAssembler assembler = newAssembler();
        RuntimeContext ctx = assembler.assemble("default", "u1", "ed018213-aaaa-bbbb-cccc-ddddeeeeffff");
        assertEquals("default__ed018213-aaaa-bbbb-cccc-ddddeeeeffff", ctx.getSessionId());
    }

    @Test
    void rejectsSeparatorInIdentityFields() {
        RuntimeContextAssembler assembler = newAssembler();
        String sep = RuntimeContextAssembler.SESSION_KEY_SEPARATOR;
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("a" + sep + "b", "u1", "s1"));
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("t", "u" + sep + "1", "s1"));
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("t", "u1", "s" + sep + "1"));
    }

    @Test
    void rejectsOverlongComposedSessionKey() {
        RuntimeContextAssembler assembler = newAssembler();
        String longSession = "x".repeat(256);
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.assemble("t", "u", longSession));
    }

    @Test
    void composeAgentStateSlotIdPrefixesUserOntoRuntimeSessionId() {
        RuntimeContextAssembler assembler = newAssembler();
        RuntimeContext ctx = assembler.assemble("tenant-a", "user-1", "sess-1");
        String slotId = assembler.composeAgentStateSlotId("tenant-a", "user-1", "sess-1");
        assertEquals(
                "user-1" + RuntimeContextAssembler.AGENT_STATE_SLOT_SEPARATOR + ctx.getSessionId(),
                slotId);
        assertEquals("user-1:tenant-a__sess-1", slotId);
    }

    @Test
    void composeAgentStateSlotIdRejectsSeparatorAndOverlong() {
        RuntimeContextAssembler assembler = newAssembler();
        String sep = RuntimeContextAssembler.SESSION_KEY_SEPARATOR;
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.composeAgentStateSlotId("a" + sep + "b", "u1", "s1"));
        assertThrows(VastCortexBadRequestException.class,
                () -> assembler.composeAgentStateSlotId("t", "u", "x".repeat(256)));
    }

    @Test
    void defaultTenantWhenHeaderMissing() {
        AgentProperties properties = new AgentProperties();
        RuntimeContextAssembler assembler = new RuntimeContextAssembler(
                properties,
                new KnowledgeContextResolver(properties, new RagProperties()));
        RuntimeContext ctx = assembler.assemble(null, "u", "s");
        assertTrue(ctx.getSessionId().startsWith(properties.getDefaultTenantId()));
        assertEquals(properties.getDefaultTenantId(), assembler.tenantIdOf(ctx));
    }
}
