package cn.com.vastbase.vastcortex.agent.context;

import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;

import java.util.List;

/**
 * 编排会话本轮知识范围，写入 {@link io.agentscope.core.agent.RuntimeContext}。
 * 测一测路径不写入本对象。
 */
public final class AgentKnowledgeScope {

    private final List<String> localKeys;
    private final List<RemoteKnowledgeBinding> remoteBindings;
    private final boolean orchestrated;

    public AgentKnowledgeScope(
            List<String> localKeys, List<RemoteKnowledgeBinding> remoteBindings) {
        this.localKeys = localKeys == null ? List.of() : List.copyOf(localKeys);
        this.remoteBindings = remoteBindings == null ? List.of() : List.copyOf(remoteBindings);
        this.orchestrated = true;
    }

    public List<String> localKeys() {
        return localKeys;
    }

    public List<RemoteKnowledgeBinding> remoteBindings() {
        return remoteBindings;
    }

    public boolean orchestrated() {
        return orchestrated;
    }

    public boolean isEmpty() {
        return localKeys.isEmpty() && remoteBindings.isEmpty();
    }

    public boolean allowsLocal(String corpusKey) {
        if (corpusKey == null || corpusKey.isBlank()) {
            return false;
        }
        return localKeys.contains(corpusKey.trim());
    }

    public boolean hasRemote() {
        return !remoteBindings.isEmpty();
    }
}
