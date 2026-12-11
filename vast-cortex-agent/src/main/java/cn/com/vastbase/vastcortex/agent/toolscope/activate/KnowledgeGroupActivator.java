package cn.com.vastbase.vastcortex.agent.toolscope.activate;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.context.SessionAgentStateSlots;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.ToolGroup;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 编排每轮开跑前：把 {@code knowledges.local} 语料组与（remote 非空时）远程检索组
 * 写入本会话 {@code activatedGroups}，使首轮即可进模型工具 schema。
 * <p>
 * Skill 侧写同一抽屉见 {@code skill.load.SkillToolGroupActivation}；本类只负责编排知识工具组。
 */
@Component
public class KnowledgeGroupActivator {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeGroupActivator.class);

    private final CorpusRegistry corpusRegistry;

    public KnowledgeGroupActivator(CorpusRegistry corpusRegistry) {
        this.corpusRegistry = corpusRegistry;
    }

    /**
     * 幂等：重复调用只追加尚未激活的组。无 {@link AgentKnowledgeScope} 时跳过（测一测）。
     *
     * @return 带可解析 AgentState 的上下文；无需激活时返回原 ctx
     */
    public RuntimeContext activate(Agent agent, Toolkit toolkit, RuntimeContext ctx) {
        if (ctx == null) {
            return RuntimeContext.builder().build();
        }
        AgentKnowledgeScope scope = ctx.get(AgentKnowledgeScope.class);
        if (scope == null || !scope.orchestrated()) {
            return ctx;
        }
        List<String> groups = new ArrayList<>();
        for (String key : scope.localKeys()) {
            if (findEnabled(key).isEmpty()) {
                continue;
            }
            groups.add(CorpusToolConstants.corpusGroupName(key));
        }
        if (scope.hasRemote()) {
            groups.add(AgentKnowledgeConstants.REMOTE_KNOWLEDGE_GROUP);
        }
        if (groups.isEmpty()) {
            return ctx;
        }
        RuntimeContext workingCtx = SessionAgentStateSlots.bind(agent, ctx);
        AgentState state = workingCtx.getAgentState();
        if (toolkit != null) {
            List<String> toActivate = new ArrayList<>();
            for (String groupName : groups) {
                ToolGroup group = toolkit.getToolGroup(groupName);
                if (group != null && !group.isActive()) {
                    toActivate.add(groupName);
                }
            }
            if (!toActivate.isEmpty()) {
                toolkit.updateToolGroups(toActivate, true);
            }
        }
        state.getToolContext().addActivatedGroups(groups);
        SessionAgentStateSlots.persist(agent, workingCtx);
        log.debug("Session activatedGroups += knowledge groups {}", groups);
        return workingCtx;
    }

    private Optional<CorpusDefinition> findEnabled(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        try {
            Optional<CorpusDefinition> found = corpusRegistry.find(CorpusKey.of(key.trim()));
            if (found.isEmpty() || !found.get().enabled()) {
                return Optional.empty();
            }
            return found;
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }

}
