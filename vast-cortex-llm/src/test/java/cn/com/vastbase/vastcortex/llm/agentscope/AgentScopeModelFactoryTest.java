package cn.com.vastbase.vastcortex.llm.agentscope;

import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatGateway;
import cn.com.vastbase.vastcortex.llm.gateway.chat.ChatModelSelection;
import cn.com.vastbase.vastcortex.llm.model.ChatDialect;
import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.PathStyle;
import io.agentscope.core.formatter.Formatter;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.extensions.model.openai.compat.deepseek.DeepSeekFormatter;
import io.agentscope.extensions.model.openai.compat.glm.GLMFormatter;
import io.agentscope.extensions.model.openai.compat.kimi.KimiFormatter;
import io.agentscope.extensions.model.openai.compat.minimax.MiniMaxFormatter;
import io.agentscope.extensions.model.openai.formatter.OpenAIChatFormatter;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentScopeModelFactoryTest {

    @Test
    void pullCacheRebuildsWhenModelIdChangesAndDoesNotCallGatewayChat() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime first = runtime("m1", "gpt-a", "sk-old");
        ChatRuntime second = runtime("m2", "gpt-b", "sk-old");
        when(gateway.currentRuntime()).thenReturn(
                Optional.of(first), Optional.of(first), Optional.of(second));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model a = factory.resolve();
        Model aAgain = factory.resolve();
        assertSame(a, aAgain);

        Model b = factory.resolve();
        assertNotSame(a, b);
        verify(gateway, never()).callUserDetailed(any(), anyString(), any());
    }

    @Test
    void pullCacheRebuildsWhenSameModelIdButApiKeyChanges() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime withOldKey = runtime("m1", "gpt-a", "2222");
        ChatRuntime withNewKey = runtime("m1", "gpt-a", "sk-valid");
        when(gateway.currentRuntime()).thenReturn(
                Optional.of(withOldKey), Optional.of(withNewKey));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model first = factory.resolve();
        Model second = factory.resolve();
        assertNotSame(first, second);
    }

    @Test
    void pullCacheRebuildsWhenPathStyleChanges() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime auto = runtime("m1", "gpt-a", "sk", PathStyle.AUTO, "https://gw.example/v1");
        ChatRuntime absolute = runtime(
                "m1", "gpt-a", "sk", PathStyle.ABSOLUTE, "https://gw.example/v1/custom-chat");
        when(gateway.currentRuntime()).thenReturn(Optional.of(auto), Optional.of(absolute));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model first = factory.resolve();
        Model second = factory.resolve();
        assertNotSame(first, second);
    }

    @Test
    void missingRuntimeThrowsUnavailable() {
        ChatGateway gateway = mock(ChatGateway.class);
        when(gateway.currentRuntime()).thenReturn(Optional.empty());
        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        assertThrows(VastCortexLLMUnavailableException.class, factory::resolve);
        verify(gateway, never()).callUserDetailed(any(), anyString(), any());
    }

    @Test
    void multiSlotCachesAreIsolatedAndReusable() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime a = runtime("slot-a", "gpt-a", "sk-a");
        ChatRuntime b = runtime("slot-b", "gpt-b", "sk-b");
        ChatModelSelection selA = new ChatModelSelection("slot-a");
        ChatModelSelection selB = new ChatModelSelection("slot-b");
        when(gateway.runtimeFor(selA)).thenReturn(Optional.of(a));
        when(gateway.runtimeFor(selB)).thenReturn(Optional.of(b));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model modelA = factory.resolve(selA);
        Model modelB = factory.resolve(selB);
        assertNotSame(modelA, modelB);
        assertSame(modelA, factory.resolve(selA));
        assertSame(modelB, factory.resolve(selB));
    }

    @Test
    void sameCatalogIdApiKeyChangeRebuildsSlot() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime oldKey = runtime("slot-a", "gpt-a", "sk-old");
        ChatRuntime newKey = runtime("slot-a", "gpt-a", "sk-new");
        ChatModelSelection sel = new ChatModelSelection("slot-a");
        when(gateway.runtimeFor(sel)).thenReturn(Optional.of(oldKey), Optional.of(newKey));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model first = factory.resolve(sel);
        Model second = factory.resolve(sel);
        assertNotSame(first, second);
    }

    @Test
    void exceedingMaxSlotsEvictsOldest() {
        ChatGateway gateway = mock(ChatGateway.class);
        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());

        Model[] kept = new Model[AgentScopeModelFactory.MODEL_CACHE_MAX_SLOTS];
        for (int i = 0; i < AgentScopeModelFactory.MODEL_CACHE_MAX_SLOTS; i++) {
            String id = "slot-" + i;
            ChatModelSelection sel = new ChatModelSelection(id);
            ChatRuntime rt = runtime(id, "gpt-" + i, "sk-" + i);
            when(gateway.runtimeFor(sel)).thenReturn(Optional.of(rt));
            kept[i] = factory.resolve(sel);
        }

        ChatModelSelection oldest = new ChatModelSelection("slot-0");
        ChatModelSelection newest = new ChatModelSelection("slot-extra");
        ChatRuntime oldestAgain = runtime("slot-0", "gpt-0", "sk-0");
        ChatRuntime extra = runtime("slot-extra", "gpt-x", "sk-x");
        when(gateway.runtimeFor(newest)).thenReturn(Optional.of(extra));
        when(gateway.runtimeFor(oldest)).thenReturn(Optional.of(oldestAgain));

        Model extraModel = factory.resolve(newest);
        Model rebuiltOldest = factory.resolve(oldest);
        assertNotSame(kept[0], rebuiltOldest);
        assertNotSame(extraModel, rebuiltOldest);
        assertSame(kept[AgentScopeModelFactory.MODEL_CACHE_MAX_SLOTS - 1],
                factory.resolve(new ChatModelSelection("slot-" + (AgentScopeModelFactory.MODEL_CACHE_MAX_SLOTS - 1))));
    }

    @Test
    void generateOptionsCarriesBudgetAndTemperature() {
        GenerateOptions options = AgentScopeModelFactory.generateOptions(modelConfig(0.7), 16384);

        assertEquals(16384, options.getMaxTokens());
        assertEquals(0.7, options.getTemperature());
    }

    @Test
    void generateOptionsOmitsBudgetWhenZeroAndTemperatureWhenNull() {
        GenerateOptions options = AgentScopeModelFactory.generateOptions(modelConfig(null), 0);

        assertNull(options.getMaxTokens());
        assertNull(options.getTemperature());
    }

    @Test
    void differentMaxTokensUseDifferentCacheSlots() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime rt = runtime("m1", "gpt-a", "sk");
        when(gateway.currentRuntime()).thenReturn(Optional.of(rt));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model a = factory.resolve(ChatModelSelection.SYSTEM_DEFAULT, 0);
        Model b = factory.resolve(ChatModelSelection.SYSTEM_DEFAULT, 16384);
        assertNotSame(a, b);
        assertSame(a, factory.resolve(ChatModelSelection.SYSTEM_DEFAULT, 0));
    }

    @Test
    void formatterForMapsDialectsToAgentScopeCompatClasses() {
        assertInstanceOf(OpenAIChatFormatter.class, AgentScopeModelFactory.formatterFor(null));
        assertInstanceOf(OpenAIChatFormatter.class, AgentScopeModelFactory.formatterFor(ChatDialect.OPENAI));
        assertInstanceOf(DeepSeekFormatter.class, AgentScopeModelFactory.formatterFor(ChatDialect.DEEPSEEK));
        assertInstanceOf(GLMFormatter.class, AgentScopeModelFactory.formatterFor(ChatDialect.GLM));
        assertInstanceOf(KimiFormatter.class, AgentScopeModelFactory.formatterFor(ChatDialect.KIMI));
        assertInstanceOf(MiniMaxFormatter.class, AgentScopeModelFactory.formatterFor(ChatDialect.MINIMAX));
    }

    @Test
    void everyBuiltinTemplateDialectHitsNonDefaultFormatter() {
        // compat.* Formatter 均继承 OpenAIChatFormatter，故用精确 Class 判断是否误走 default
        for (var template : cn.com.vastbase.vastcortex.llm.support.BuiltinProviderTemplates.all()) {
            Formatter<?, ?, ?> formatter = AgentScopeModelFactory.formatterFor(template.getChatDialect());
            assertFalse(formatter.getClass().equals(OpenAIChatFormatter.class),
                    () -> "template " + template.getTemplateId()
                            + " dialect fell back to OpenAIChatFormatter; add formatterFor case");
        }
    }

    @Test
    void pullCacheRebuildsWhenChatDialectChanges() {
        ChatGateway gateway = mock(ChatGateway.class);
        ChatRuntime openai = runtime("m1", "gpt-a", "sk", PathStyle.AUTO, "https://example.test/v1",
                ChatDialect.OPENAI);
        ChatRuntime glm = runtime("m1", "gpt-a", "sk", PathStyle.AUTO, "https://example.test/v1",
                ChatDialect.GLM);
        when(gateway.currentRuntime()).thenReturn(Optional.of(openai), Optional.of(glm));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model first = factory.resolve();
        Model second = factory.resolve();
        assertNotSame(first, second);
    }

    @Test
    void generateOptionsUnaffectedByDialectChoice() {
        ModelConfig snapshot = modelConfig(0.5);
        snapshot.setChatDialect(ChatDialect.GLM);
        GenerateOptions options = AgentScopeModelFactory.generateOptions(snapshot, 2048);
        assertEquals(2048, options.getMaxTokens());
        assertEquals(0.5, options.getTemperature());
        // 方言只影响 Formatter；工厂级 GenerateOptions 仍只带 temperature/maxTokens
        Formatter<?, ?, ?> formatter = AgentScopeModelFactory.formatterFor(snapshot.getChatDialect());
        assertInstanceOf(GLMFormatter.class, formatter);
    }

    @Test
    void resolveContextWindowPrefersExplicitMetadata() {
        ModelConfig snapshot = modelConfig(0.2);
        snapshot.setModel("unknown-private-alias");
        snapshot.setContextWindowTokens(64_000);
        assertEquals(64_000, AgentScopeModelFactory.resolveContextWindowSize(snapshot));
    }

    @Test
    void resolveContextWindowFallsBackToDialectTable() {
        ModelConfig snapshot = modelConfig(0.2);
        snapshot.setModel("deepseek-v4-pro");
        snapshot.setChatDialect(ChatDialect.DEEPSEEK);
        // AgentScope 2.0.5 方言表将 deepseek-v4-pro 窗口调整为 1_048_576
        assertEquals(1_048_576, AgentScopeModelFactory.resolveContextWindowSize(snapshot));
    }

    @Test
    void resolveContextWindowUnknownReturnsZero() {
        ModelConfig snapshot = modelConfig(0.2);
        snapshot.setModel("private-custom-v1");
        snapshot.setChatDialect(ChatDialect.OPENAI);
        assertEquals(0, AgentScopeModelFactory.resolveContextWindowSize(snapshot));
    }

    @Test
    void hotSwapReportsDefaultContextWindow() {
        ChatGateway gateway = mock(ChatGateway.class);
        ModelConfig cfg = modelConfig(0.2);
        cfg.setModel("gpt-4o");
        cfg.setContextWindowTokens(128_000);
        ChatRuntime runtime = new ChatRuntime(
                "m1", "m1", mock(ChatModel.class), mock(ChatClient.class), cfg);
        when(gateway.currentRuntime()).thenReturn(Optional.of(runtime));

        AgentScopeModelFactory factory = new AgentScopeModelFactory(gateway, new LlmProperties());
        Model hot = factory.hotSwapModel(() -> 0);
        assertEquals(128_000, hot.getContextWindowSize());
    }

    private static ModelConfig modelConfig(Double temperature) {
        return new ModelConfig(
                "m1", "m1", ModelType.CHAT, "https://example.test/v1", "sk-test", "gpt-a", temperature, null);
    }

    private static ChatRuntime runtime(String id, String model, String apiKey) {
        return runtime(id, model, apiKey, PathStyle.AUTO, "https://example.test/v1", ChatDialect.OPENAI);
    }

    private static ChatRuntime runtime(String id, String model, String apiKey, PathStyle pathStyle, String baseUrl) {
        return runtime(id, model, apiKey, pathStyle, baseUrl, ChatDialect.OPENAI);
    }

    private static ChatRuntime runtime(String id, String model, String apiKey, PathStyle pathStyle,
                                       String baseUrl, String chatDialect) {
        ModelConfig config = new ModelConfig(
                id, id, ModelType.CHAT, baseUrl, apiKey, model, 0.2, null);
        config.setPathStyle(pathStyle);
        config.setChatDialect(chatDialect);
        ChatModel chatModel = mock(ChatModel.class);
        ChatClient chatClient = mock(ChatClient.class);
        return new ChatRuntime(id, id, chatModel, chatClient, config);
    }
}
