package cn.com.vastbase.vastcortex.llm;

import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchitectureBoundaryTest {

    @Test
    void chatGatewayExposesOnlySpringAi() throws Exception {
        assertEquals(ChatModel.class, optionalElementType(ChatGateway.class.getMethod("chatModel")));
        assertTrue(Arrays.stream(ChatGateway.class.getMethods())
                .flatMap(method -> Arrays.stream(new Class<?>[]{method.getReturnType()}))
                .noneMatch(type -> type.getName().startsWith("io.agentscope")));
        assertFalse(Arrays.stream(ChatGateway.class.getMethods())
                .anyMatch(m -> m.getName().equals("chatClient") || m.getName().equals("agentScopeModel")));
    }

    @Test
    void llmAllowsAgentScopeModelStackButNotMcpSdk() {
        assertTrue(loadClass("io.agentscope.core.model.Model").isPresent());
        assertFalse(loadClass("io.agentscope.harness.agent.HarnessAgent").isPresent());
        assertFalse(loadClass("io.modelcontextprotocol.spec.McpSchema").isPresent());
    }

    private static Optional<Class<?>> loadClass(String name) {
        try {
            return Optional.of(Class.forName(name));
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        }
    }

    private static Class<?> optionalElementType(Method method) {
        return (Class<?>) ((java.lang.reflect.ParameterizedType) method.getGenericReturnType())
                .getActualTypeArguments()[0];
    }
}
