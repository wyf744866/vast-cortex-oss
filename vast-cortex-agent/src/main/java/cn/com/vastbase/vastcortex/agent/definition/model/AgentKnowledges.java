package cn.com.vastbase.vastcortex.agent.definition.model;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonPOJOBuilder;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 编排 Agent 显式知识范围：本地语料 key + 远程连接/数据集绑定。
 * 省略或 null 归一为两项皆空；不接受 {@code "all"}。
 */
@JsonDeserialize(builder = AgentKnowledges.Builder.class)
public final class AgentKnowledges {

    private final List<String> local;
    private final List<RemoteKnowledgeBinding> remote;

    private AgentKnowledges(List<String> local, List<RemoteKnowledgeBinding> remote) {
        this.local = local;
        this.remote = remote;
    }

    public static AgentKnowledges empty() {
        return new AgentKnowledges(List.of(), List.of());
    }

    public static AgentKnowledges of(List<String> local, List<RemoteKnowledgeBinding> remote) {
        return create(local, remote);
    }

    @JsonProperty("local")
    public List<String> local() {
        return local;
    }

    @JsonProperty("remote")
    public List<RemoteKnowledgeBinding> remote() {
        return remote;
    }

    @JsonIgnore
    public boolean isEmpty() {
        return local.isEmpty() && remote.isEmpty();
    }

    private static AgentKnowledges create(List<String> local, List<RemoteKnowledgeBinding> remote) {
        List<String> localKeys = normalizeLocal(local);
        List<RemoteKnowledgeBinding> remoteBindings = normalizeRemote(remote);
        if (localKeys.size() > AgentDefinitionConstants.KNOWLEDGES_LOCAL_MAX_ITEMS) {
            throw new VastCortexBadRequestException(
                    "knowledges.local exceeds " + AgentDefinitionConstants.KNOWLEDGES_LOCAL_MAX_ITEMS);
        }
        return new AgentKnowledges(localKeys, remoteBindings);
    }

    private static List<String> normalizeLocal(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> keys = new ArrayList<>();
        for (String item : raw) {
            String key = item == null ? "" : item.trim();
            if (key.isEmpty()) {
                throw new VastCortexBadRequestException("knowledges.local item must not be blank");
            }
            if (!keys.contains(key)) {
                keys.add(key);
            }
        }
        return List.copyOf(keys);
    }

    private static List<RemoteKnowledgeBinding> normalizeRemote(List<RemoteKnowledgeBinding> raw) {
        if (raw == null) {
            return List.of();
        }
        List<RemoteKnowledgeBinding> bindings = new ArrayList<>();
        Set<String> connectionIds = new HashSet<>();
        for (RemoteKnowledgeBinding binding : raw) {
            if (binding == null) {
                throw new VastCortexBadRequestException("knowledges.remote item must not be null");
            }
            if (!connectionIds.add(binding.connectionId())) {
                throw new VastCortexBadRequestException(
                        "knowledges.remote duplicate connectionId: " + binding.connectionId());
            }
            bindings.add(binding);
        }
        return List.copyOf(bindings);
    }

    @JsonPOJOBuilder(withPrefix = "")
    public static final class Builder {

        private List<String> local;
        private List<RemoteKnowledgeBinding> remote;

        public Builder local(List<String> local) {
            this.local = local;
            return this;
        }

        public Builder remote(List<RemoteKnowledgeBinding> remote) {
            this.remote = remote;
            return this;
        }

        @JsonAnySetter
        public void unknown(String field, Object ignored) {
            throw new VastCortexBadRequestException("unknown knowledges field: " + field);
        }

        public AgentKnowledges build() {
            return create(local, remote);
        }
    }
}
