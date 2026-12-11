package cn.com.vastbase.vastcortex.agent.definition.turn;

import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRunProfile;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.middleware.MiddlewareBase;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 有 {@link AgentRunProfile} 时用快照提示词替换 Harness 基础段；无 profile 透传。
 * {@link AgentKnowledgeScope} 非空时追加知识库检索段落（只列当前 enabled 的语料）。
 * Skill 正文由统一加载管线以等价 {@code load_skill_through_path} 结果注入会话上下文，
 * 不再往系统提示粘贴 Skill 正文或 activation notice。
 */
@Component
public class AgentPromptMiddleware implements MiddlewareBase {

    private final CorpusRegistry corpusRegistry;

    public AgentPromptMiddleware(CorpusRegistry corpusRegistry) {
        this.corpusRegistry = corpusRegistry;
    }

    @Override
    public int order() {
        return AgentDefinitionConstants.AGENT_PROMPT_MIDDLEWARE_ORDER;
    }

    @Override
    public Mono<String> onSystemPrompt(Agent agent, RuntimeContext ctx, String currentPrompt) {
        return Mono.just(resolvePrompt(ctx, currentPrompt));
    }

    private String resolvePrompt(RuntimeContext ctx, String currentPrompt) {
        String base = resolveBasePrompt(ctx, currentPrompt);
        String guide = renderKnowledgeGuide(ctx);
        if (guide == null || guide.isBlank()) {
            return base;
        }
        if (base.isBlank()) {
            return guide;
        }
        return base + "\n\n" + guide;
    }

    private static String resolveBasePrompt(RuntimeContext ctx, String currentPrompt) {
        String fallback = currentPrompt == null ? "" : currentPrompt;
        if (ctx == null) {
            return fallback;
        }
        AgentRunProfile profile = ctx.get(AgentRunProfile.class);
        if (profile == null) {
            return fallback;
        }
        String prompt = profile.systemPrompt();
        if (prompt == null || prompt.isBlank()) {
            return AgentDefinitionConstants.DEFAULT_SYS_PROMPT;
        }
        return prompt;
    }

    private String renderKnowledgeGuide(RuntimeContext ctx) {
        if (ctx == null) {
            return null;
        }
        AgentKnowledgeScope scope = ctx.get(AgentKnowledgeScope.class);
        if (scope == null || scope.isEmpty()) {
            return null;
        }
        List<String> localLines = new ArrayList<>();
        for (String key : scope.localKeys()) {
            Optional<CorpusDefinition> found = findEnabled(key);
            if (found.isEmpty()) {
                continue;
            }
            localLines.add("- `" + CorpusToolConstants.toolNameForCorpus(key) + "`（" + key + "）");
        }
        List<String> remoteLines = new ArrayList<>();
        for (RemoteKnowledgeBinding binding : scope.remoteBindings()) {
            for (RemoteDatasetRef dataset : binding.datasets()) {
                remoteLines.add(
                        "- `"
                                + dataset.name()
                                + "`（id="
                                + dataset.id()
                                + ", connection="
                                + binding.connectionId()
                                + "）→ `"
                                + AgentKnowledgeConstants.SEARCH_REMOTE_KNOWLEDGE_TOOL
                                + "`");
            }
        }
        if (localLines.isEmpty() && remoteLines.isEmpty()) {
            return null;
        }
        String localBlock = localLines.isEmpty() ? "（无）" : String.join("\n", localLines);
        String remoteBlock = remoteLines.isEmpty() ? "（无）" : String.join("\n", remoteLines);
        return AgentKnowledgeConstants.KNOWLEDGE_GUIDE_TEMPLATE.formatted(localBlock, remoteBlock).strip();
    }

    private Optional<CorpusDefinition> findEnabled(String key) {
        if (key == null || key.isBlank()) {
            return Optional.empty();
        }
        try {
            return corpusRegistry.find(CorpusKey.of(key.trim())).filter(CorpusDefinition::enabled);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
