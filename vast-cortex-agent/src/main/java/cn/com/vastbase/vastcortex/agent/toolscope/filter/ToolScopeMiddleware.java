package cn.com.vastbase.vastcortex.agent.toolscope.filter;

import cn.com.vastbase.vastcortex.agent.assembly.BuiltinToolCatalog;
import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.context.AgentKnowledgeScope;
import cn.com.vastbase.vastcortex.agent.context.AgentMcpScope;
import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentRunProfile;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusSearchTool;
import cn.com.vastbase.vastcortex.agent.tool.remote.RemoteKnowledgeSearchTool;
import io.agentscope.core.agent.Agent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.event.ToolResultStartEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.message.ToolResultState;
import io.agentscope.core.message.ToolUseBlock;
import io.agentscope.core.middleware.ActingInput;
import io.agentscope.core.middleware.MiddlewareBase;
import io.agentscope.core.middleware.ModelCallInput;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.SkillToolGroup;
import io.agentscope.core.tool.mcp.McpTool;
import io.agentscope.core.tool.ToolGroup;
import io.agentscope.core.tool.ToolResultMessageBuilder;
import io.agentscope.core.tool.Toolkit;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 按本轮装配策略收窄模型可见工具，并拒绝越权调用。
 * <p>
 * 测一测没有编排快照：Skill 只放已启用的，MCP 走本轮 {@link AgentMcpScope}，
 * 内置工具放行目录里除写操作以外的名字。
 * 编排有快照：Skill、MCP、内置工具分别按快照名单。
 * 语料工具与远程检索工具按实例类型识别，不再落入「其余工具一律放行」。
 * <p>
 * Skill 绑定工具的可见性遵循 activateOnSkill：ReAct 用会话
 * {@code ToolContext.activatedGroups} 解析 schema。平台 / 模型 load 均经统一管线写入
 * activatedGroups；本中间件只做范围过滤与 schema 重建，不再从提示侧反推激活。
 */
@Component
public class ToolScopeMiddleware implements MiddlewareBase {

    private static final String DENY_MESSAGE = "tool not allowed for this agent";

    private final OverlaySkillCatalog skillCatalog;
    private final AgentProperties agentProperties;
    private final KnowledgeQaScopeService knowledgeQaScopeService;

    public ToolScopeMiddleware(
            OverlaySkillCatalog skillCatalog,
            AgentProperties agentProperties,
            KnowledgeQaScopeService knowledgeQaScopeService) {
        this.skillCatalog = skillCatalog;
        this.agentProperties = agentProperties;
        this.knowledgeQaScopeService = knowledgeQaScopeService;
    }

    @Override
    public int order() {
        return AgentDefinitionConstants.AGENT_TOOL_SCOPE_MIDDLEWARE_ORDER;
    }

    @Override
    public Flux<AgentEvent> onModelCall(
            Agent agent,
            RuntimeContext ctx,
            ModelCallInput input,
            Function<ModelCallInput, Flux<AgentEvent>> next) {
        Set<String> allowed = resolveAllowedToolNames(agent, ctx);
        List<ToolSchema> sourceTools = resolveSourceTools(agent, ctx, input);
        if (sourceTools == null || sourceTools.isEmpty()) {
            return next.apply(input);
        }
        List<ToolSchema> filtered = new ArrayList<>();
        for (ToolSchema tool : sourceTools) {
            if (tool == null || tool.getName() == null) {
                continue;
            }
            if (allowed.contains(tool.getName())) {
                filtered.add(tool);
            }
        }
        return next.apply(new ModelCallInput(input.messages(), filtered, input.options(), input.model()));
    }

    @Override
    public Flux<AgentEvent> onActing(
            Agent agent,
            RuntimeContext ctx,
            ActingInput input,
            Function<ActingInput, Flux<AgentEvent>> next) {
        if (input == null || input.toolCalls() == null) {
            return next.apply(input);
        }
        Set<String> allowed = resolveAllowedToolNames(agent, ctx);
        List<ToolUseBlock> permitted = new ArrayList<>();
        List<ToolUseBlock> denied = new ArrayList<>();
        for (ToolUseBlock call : input.toolCalls()) {
            if (call == null) {
                continue;
            }
            String name = call.getName();
            if (name != null && allowed.contains(name)) {
                permitted.add(call);
            } else {
                denied.add(call);
            }
        }
        if (denied.isEmpty()) {
            return next.apply(input);
        }
        AgentState state = RuntimeContext.resolveAgentState(ctx, agent);
        String replyId = state.getReplyId();
        String agentName = agent.getName();
        Flux<AgentEvent> deniedFlux = Flux.defer(() -> {
            List<AgentEvent> events = new ArrayList<>();
            for (ToolUseBlock call : denied) {
                ToolResultBlock result = ToolResultBlock.text(DENY_MESSAGE)
                        .withIdAndName(call.getId(), call.getName())
                        .withState(ToolResultState.ERROR);
                Msg msg = ToolResultMessageBuilder.buildToolResultMsg(result, call, agentName);
                state.contextMutable().add(msg);
                events.add(new ToolResultStartEvent(replyId, call.getId(), call.getName()));
                events.add(new ToolResultTextDeltaEvent(
                        replyId, call.getId(), call.getName(), DENY_MESSAGE));
                events.add(new ToolResultEndEvent(
                        replyId, call.getId(), call.getName(), ToolResultState.ERROR));
            }
            return Flux.fromIterable(events);
        });
        if (permitted.isEmpty()) {
            return deniedFlux;
        }
        return deniedFlux.concatWith(next.apply(new ActingInput(permitted)));
    }

    /**
     * 以会话 activatedGroups 重算 schema，再并上 input 里多出来的外部工具（若有）。
     */
    private static List<ToolSchema> resolveSourceTools(
            Agent agent, RuntimeContext ctx, ModelCallInput input) {
        List<ToolSchema> inputTools = input == null ? null : input.tools();
        if (agent == null || agent.getToolkit() == null) {
            return inputTools;
        }
        AgentState state = RuntimeContext.resolveAgentState(ctx, agent);
        if (state == null) {
            return inputTools;
        }
        List<ToolSchema> live = agent.getToolkit().getToolSchemas(state.getToolContext().getActivatedGroups());
        if (inputTools == null || inputTools.isEmpty()) {
            return live;
        }
        Map<String, ToolSchema> byName = new LinkedHashMap<>();
        if (live != null) {
            for (ToolSchema schema : live) {
                if (schema != null && schema.getName() != null) {
                    byName.put(schema.getName(), schema);
                }
            }
        }
        for (ToolSchema schema : inputTools) {
            if (schema == null || schema.getName() == null) {
                continue;
            }
            if (!byName.containsKey(schema.getName())) {
                byName.put(schema.getName(), schema);
            }
        }
        return new ArrayList<>(byName.values());
    }

    /** @return 本轮允许的工具名；上下文或 Toolkit 缺失时为空集 */
    Set<String> resolveAllowedToolNames(Agent agent, RuntimeContext ctx) {
        if (ctx == null || agent == null || agent.getToolkit() == null) {
            return Set.of();
        }
        Toolkit toolkit = agent.getToolkit();
        Set<String> allTools = toolkit.getToolNames();
        AgentMcpScope mcpScope = ctx.get(AgentMcpScope.class);
        AgentRunProfile profile = ctx.get(AgentRunProfile.class);
        if (allTools == null || allTools.isEmpty()) {
            return Set.of();
        }
        Map<String, OverlaySkillCatalog.SkillView> byName =
                skillCatalog.mapEffective(agentProperties.getDefaultTenantId());
        Set<String> skillBoundTools = collectSkillBoundTools(toolkit, byName);
        boolean orchestrated = profile != null;
        AgentDefinitionConfig snapshot = orchestrated ? profile.snapshot() : null;
        Set<String> allowedSkillTools = collectAllowedSkillTools(toolkit, snapshot, ctx, byName);
        Set<String> selectedBuiltins = orchestrated ? new HashSet<>(snapshot.builtins()) : null;
        AgentKnowledgeScope knowledgeScope = ctx.get(AgentKnowledgeScope.class);
        Set<String> allowed = new HashSet<>();
        for (String toolName : allTools) {
            AgentTool tool = toolkit.getTool(toolName);
            if (tool instanceof McpTool mcpTool) {
                if (mcpScope != null && mcpScope.allows(mcpTool.getClientName())) {
                    allowed.add(toolName);
                }
                continue;
            }
            if (tool instanceof CorpusSearchTool corpusTool) {
                if (allowsCorpusTool(
                        corpusTool, orchestrated, knowledgeScope, allowedSkillTools.contains(toolName))) {
                    allowed.add(toolName);
                }
                continue;
            }
            if (tool instanceof RemoteKnowledgeSearchTool) {
                if (orchestrated && knowledgeScope != null && knowledgeScope.hasRemote()) {
                    allowed.add(toolName);
                }
                continue;
            }
            if (skillBoundTools.contains(toolName)) {
                if (allowedSkillTools.contains(toolName)) {
                    allowed.add(toolName);
                }
                continue;
            }
            if (BuiltinToolCatalog.isShellTool(toolName)) {
                // shell 不在 builtins 目录里：编排只看快照 shell；测一测建壳已 disableShellTool。
                if (orchestrated && snapshot.shell()) {
                    allowed.add(toolName);
                }
                continue;
            }
            if (BuiltinToolCatalog.contains(toolName)) {
                // 测一测：写工具在建壳时已由 tools.json deny 卸掉，这里只按壳上现存名单放行。
                if (!orchestrated || selectedBuiltins.contains(toolName)) {
                    allowed.add(toolName);
                }
                continue;
            }
            allowed.add(toolName);
        }
        return allowed;
    }

    private boolean allowsCorpusTool(
            CorpusSearchTool tool,
            boolean orchestrated,
            AgentKnowledgeScope knowledgeScope,
            boolean inAllowedSkillGroup) {
        if (inAllowedSkillGroup) {
            return true;
        }
        String key = tool.corpusKey().value();
        if (orchestrated) {
            return knowledgeScope != null && knowledgeScope.allowsLocal(key);
        }
        return knowledgeQaScopeService.allowsCorpus(key);
    }

    private Set<String> collectSkillBoundTools(
            Toolkit toolkit, Map<String, OverlaySkillCatalog.SkillView> byName) {
        Set<String> bound = new HashSet<>();
        for (OverlaySkillCatalog.SkillView view : byName.values()) {
            List<String> groups = toolkit.findSkillToolGroupsByActivateOnSkill(view.name());
            addGroupTools(toolkit, groups, bound);
        }
        return bound;
    }

    private Set<String> collectAllowedSkillTools(
            Toolkit toolkit,
            AgentDefinitionConfig snapshot,
            RuntimeContext ctx,
            Map<String, OverlaySkillCatalog.SkillView> byName) {
        Set<String> allowed = new HashSet<>();
        SkillFilter filter = ctx.get(SkillFilter.class);
        List<String> skillNames;
        if (snapshot == null || snapshot.allSkills()) {
            skillNames = new ArrayList<>();
            for (OverlaySkillCatalog.SkillView view : byName.values()) {
                if (view.enabled()) {
                    skillNames.add(view.name());
                }
            }
        } else {
            skillNames = snapshot.skills();
        }
        for (String skillName : skillNames) {
            if (filter != null && !filter.isAllowed(skillName)) {
                continue;
            }
            List<String> groups = toolkit.findSkillToolGroupsByActivateOnSkill(skillName);
            addGroupTools(toolkit, groups, allowed);
        }
        return allowed;
    }

    private static void addGroupTools(Toolkit toolkit, List<String> groups, Set<String> out) {
        if (groups == null) {
            return;
        }
        for (String groupName : groups) {
            ToolGroup group = toolkit.getToolGroup(groupName);
            if (group == null) {
                continue;
            }
            if (!(group instanceof SkillToolGroup)) {
                continue;
            }
            Set<String> tools = group.getTools();
            if (tools != null) {
                out.addAll(tools);
            }
        }
    }
}
