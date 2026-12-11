package cn.com.vastbase.vastcortex.agent.definition.runtime;

import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class AgentHarnessSpecTest {

    @Test
    void fromCachesByConfigIdentity() {
        AgentDefinitionConfig snapshot =
                AgentDefinitionConfig.of("p", "chat-1", true, List.of());

        AgentHarnessSpec first = AgentHarnessSpec.from(snapshot);
        AgentHarnessSpec second = AgentHarnessSpec.from(snapshot);

        assertSame(first, second);
    }

    @Test
    void fromDoesNotConfuseEqualButDistinctConfigs() {
        AgentDefinitionConfig a = AgentDefinitionConfig.of("p", "chat-1", true, List.of());
        AgentDefinitionConfig b = AgentDefinitionConfig.of("p", "chat-1", true, List.of());

        assertNotSame(a, b);
        // 内容相等但实例不同：WeakHashMap 按身份区分，各算各的（可接受）
        AgentHarnessSpec specA = AgentHarnessSpec.from(a);
        AgentHarnessSpec specB = AgentHarnessSpec.from(b);
        assertNotSame(specA, specB);
    }
}
