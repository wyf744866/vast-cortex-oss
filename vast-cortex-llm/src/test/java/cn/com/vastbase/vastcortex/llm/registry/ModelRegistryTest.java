package cn.com.vastbase.vastcortex.llm.registry;

import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ModelRegistryTest {

    @Test
    void registerReplacesSameId() {
        ModelRegistry registry = new ModelRegistry();
        ChatRuntime first = runtime("m1");
        ChatRuntime second = runtime("m1");
        registry.register(first);
        registry.register(second);
        assertSame(second, registry.findById("m1"));
    }

    @Test
    void unregisterRemovesById() {
        ModelRegistry registry = new ModelRegistry();
        registry.register(runtime("m1"));
        registry.unregister("m1");
        assertNull(registry.findById("m1"));
    }

    @Test
    void unregisterUnknownIdIsNoOp() {
        ModelRegistry registry = new ModelRegistry();
        registry.register(runtime("m1"));
        registry.unregister("other");
        assertEquals("m1", registry.findById("m1").modelId());
    }

    private static ChatRuntime runtime(String id) {
        return new ChatRuntime(id, id, null, null, null);
    }
}
