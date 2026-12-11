package cn.com.vastbase.vastcortex.agent.skill.load;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.session.scenario.ScenarioSkillResolver;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.ClasspathSkillRepository;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.skill.runtime.SkillLoadTool;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SkillToolGroupMiddlewareTest {

    private static final String MANUAL_GROUP = CorpusToolConstants.corpusGroupName("manual");

    @TempDir
    Path workspace;

    @Test
    void activatesProbeKnowledgeGroupsOnSuccessfulLoad() throws Exception {
        AgentProperties properties = new AgentProperties();
        properties.setWorkspaceDir(workspace.toString());
        ClasspathSkillRepository bundled = new ClasspathSkillRepository(properties.getClasspathSkillsRoot());
        bundled.setWriteable(false);
        OverlaySkillCatalog catalog = new OverlaySkillCatalog(bundled, null);
        KnowledgeQaScopeService knowledgeQaScope = mock(KnowledgeQaScopeService.class);
        when(knowledgeQaScope.resolveEffectiveKeys()).thenReturn(Set.of("manual"));
        SkillToolGroupActivation activation = new SkillToolGroupActivation(catalog, properties, knowledgeQaScope);
        SkillToolGroupMiddleware middleware = new SkillToolGroupMiddleware(activation);

        Toolkit toolkit = new Toolkit();
        toolkit.createToolGroup(MANUAL_GROUP, "manual search", false);
        ReActAgent agent = ReActAgent.builder()
                .name("test")
                .sysPrompt("test")
                .model(new StubModel())
                .toolkit(toolkit)
                .build();

        RuntimeContext ctx = RuntimeContext.builder()
                .put(SkillFilter.class, SkillFilter.only(ScenarioSkillResolver.SKILL_KNOWLEDGE_QA))
                .build();
        ToolUseBlock loadCall = ToolUseBlock.builder()
                .id("tc-load")
                .name(SkillLoadTool.TOOL_NAME)
                .input(Map.of(
                        "skillId", ScenarioSkillResolver.SKILL_KNOWLEDGE_QA,
                        "path", "SKILL.md"))
                .build();
        ActingInput input = new ActingInput(List.of(loadCall));
        middleware.onActing(
                agent,
                ctx,
                input,
                ignored -> Flux.just(new ToolResultEndEvent(
                        "reply-1", "tc-load", SkillLoadTool.TOOL_NAME, ToolResultState.SUCCESS)))
                .blockLast();
        assertTrue(agent.getToolkit().getToolGroup(MANUAL_GROUP).isActive());
        agent.close();
    }

    private static final class StubModel implements Model {
        @Override
        public Flux<ChatResponse> stream(List<Msg> msgs, List<ToolSchema> tools, GenerateOptions options) {
            return Flux.empty();
        }

        @Override
        public String getModelName() {
            return "stub";
        }
    }
}