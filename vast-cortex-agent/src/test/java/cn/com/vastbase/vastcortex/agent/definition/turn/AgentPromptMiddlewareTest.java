package cn.com.vastbase.vastcortex.agent.definition.turn;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRunProfile;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.agent.RuntimeContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentPromptMiddlewareTest {

    @Mock
    private CorpusRegistry corpusRegistry;

    private AgentPromptMiddleware middleware;

    @BeforeEach
    void setUp() {
        middleware = new AgentPromptMiddleware(corpusRegistry);
    }

    @Test
    void replacesBasePromptWhenProfilePresent() {
        AgentDefinitionConfig snapshot = AgentDefinitionConfig.of(
                "你是运维助手", "chat-1", true, List.of());
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .put(AgentRunProfile.class, new AgentRunProfile(snapshot))
                .build();
        String result = middleware
                .onSystemPrompt(null, ctx, AgentDefinitionConstants.DEFAULT_SYS_PROMPT)
                .block();
        assertEquals("你是运维助手", result);
    }

    @Test
    void passesThroughWithoutProfile() {
        RuntimeContext ctx = RuntimeContext.builder().userId("u").sessionId("s").build();
        String result = middleware
                .onSystemPrompt(null, ctx, AgentDefinitionConstants.DEFAULT_SYS_PROMPT)
                .block();
        assertEquals(AgentDefinitionConstants.DEFAULT_SYS_PROMPT, result);
    }

    @Test
    void doesNotAppendSkillBodyOrActivationNotice() {
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .build();
        String result = middleware.onSystemPrompt(null, ctx, "base").block();
        assertEquals("base", result);
        assertFalse(result.contains("# Loaded skill:"));
        assertFalse(result.contains("# 本轮平台已激活 Skill:"));
    }

    @Test
    void appendsKnowledgeGuideWhenScopePresent() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(enabledManual()));
        RemoteKnowledgeBinding remote = RemoteKnowledgeBinding.of(
                "rk-1", List.of(RemoteDatasetRef.of("d1", "FAQ")));
        AgentKnowledgeScope scope = new AgentKnowledgeScope(List.of("manual"), List.of(remote));
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .put(AgentKnowledgeScope.class, scope)
                .build();

        String result = middleware.onSystemPrompt(null, ctx, "base").block();
        assertTrue(result.startsWith("base\n\n"));
        assertTrue(result.contains("## 知识库检索"));
        assertTrue(result.contains(CorpusToolConstants.toolNameForCorpus("manual")));
        assertTrue(result.contains(AgentKnowledgeConstants.SEARCH_REMOTE_KNOWLEDGE_TOOL));
        assertTrue(result.contains("FAQ"));
        assertTrue(result.contains("必须传入 `dataset`"));
    }

    @Test
    void knowledgeGuideListsOnlyEnabledCorpora() {
        when(corpusRegistry.find(BundledCorpusKeys.MANUAL)).thenReturn(Optional.of(enabledManual()));
        CorpusDefinition disabledFaq = new CorpusDefinition(
                CorpusKey.of("faq"),
                "faq",
                "faq",
                CorpusOrigin.MANAGED,
                "faq",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                0,
                false,
                false);
        when(corpusRegistry.find(CorpusKey.of("faq"))).thenReturn(Optional.of(disabledFaq));

        AgentKnowledgeScope scope = new AgentKnowledgeScope(List.of("manual", "faq"), List.of());
        RuntimeContext ctx = RuntimeContext.builder()
                .userId("u")
                .sessionId("s")
                .put(AgentKnowledgeScope.class, scope)
                .build();

        String result = middleware.onSystemPrompt(null, ctx, "base").block();
        assertTrue(result.contains(CorpusToolConstants.toolNameForCorpus("manual")));
        assertFalse(result.contains(CorpusToolConstants.toolNameForCorpus("faq")));
    }

    @Test
    void noKnowledgeScopeLeavesBasePrompt() {
        RuntimeContext ctx = RuntimeContext.builder().userId("u").sessionId("s").build();
        String result = middleware.onSystemPrompt(null, ctx, "base").block();
        assertEquals("base", result);
        assertFalse(result.contains("## 知识库检索"));
    }

    private static CorpusDefinition enabledManual() {
        return new CorpusDefinition(
                BundledCorpusKeys.MANUAL,
                "manual",
                "manual",
                CorpusOrigin.BUNDLED,
                "manual",
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.MANUAL_PDF_STRUCTURE),
                0,
                0,
                true,
                false);
    }
}
