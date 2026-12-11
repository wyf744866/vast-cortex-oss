package cn.com.vastbase.vastcortex.llm.gateway.chat;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.llm.config.LlmProperties;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import cn.com.vastbase.vastcortex.llm.model.EmbeddingRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelType;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.support.LlmFailureMessages;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.time.Duration;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DefaultChatGatewayTest {

    private static final String SESSION_BOUND_HINT = "当前选用的模型已不可用";

    private static LlmFailureMessages messages() {
        LlmProperties props = new LlmProperties();
        props.setReadTimeout(Duration.ofMinutes(5));
        props.setConnectTimeout(Duration.ofSeconds(10));
        return new LlmFailureMessages(props);
    }

    @Test
    void convertUsesAssignedDefault() {
        ModelRegistry registry = new ModelRegistry();
        ChatRuntime assigned = runtime("default-model", true);
        registry.register(assigned);

        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(enabled("default-model")));

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        assertTrue(gateway.isEnabled());
        assertSame(assigned, gateway.currentRuntime().orElseThrow());
    }

    @Test
    void unavailableWhenDefaultUnassigned() {
        ModelRegistry registry = new ModelRegistry();
        registry.register(runtime("other", true));
        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.empty());

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        assertFalse(gateway.isEnabled());
        assertEquals(Optional.empty(), gateway.currentRuntime());
    }

    @Test
    void resolvesByCatalogModelId() {
        ModelRegistry registry = new ModelRegistry();
        ChatRuntime selected = runtime("catalog-a", true);
        registry.register(selected);
        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.empty());

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        ChatModelSelection selection = new ChatModelSelection("catalog-a");
        assertSame(selected, gateway.runtimeFor(selection).orElseThrow());
        assertFalse(gateway.isEnabled());
    }

    @Test
    void unspecifiedSelectionFollowsDefaultAlias() {
        ModelRegistry registry = new ModelRegistry();
        ChatRuntime assigned = runtime("default-model", true);
        ChatRuntime other = runtime("other", true);
        registry.register(assigned);
        registry.register(other);

        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.assigned(SystemModelAliases.DEFAULT)).thenReturn(Optional.of(enabled("default-model")));

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        assertSame(assigned, gateway.runtimeFor(ChatModelSelection.SYSTEM_DEFAULT).orElseThrow());
        assertSame(assigned, gateway.runtimeFor(new ChatModelSelection("  ")).orElseThrow());
        assertSame(assigned, gateway.runtimeFor(null).orElseThrow());
    }

    @Test
    void rejectsNonChatCatalogModel() {
        ModelRegistry registry = new ModelRegistry();
        ModelConfig embCfg = config("emb-1", ModelType.EMBEDDING, true);
        registry.register(new EmbeddingRuntime("emb-1", "emb", null, embCfg, 768));
        SystemModelService systemModels = mock(SystemModelService.class);

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> gateway.runtimeFor(new ChatModelSelection("emb-1")));
        assertTrue(ex.getMessage().contains(SESSION_BOUND_HINT));
    }

    @Test
    void rejectsDisabledCatalogModel() {
        ModelRegistry registry = new ModelRegistry();
        registry.register(runtime("disabled-chat", false));
        SystemModelService systemModels = mock(SystemModelService.class);

        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> gateway.runtimeFor(new ChatModelSelection("disabled-chat")));
        assertTrue(ex.getMessage().contains(SESSION_BOUND_HINT));
    }

    @Test
    void rejectsMissingCatalogModel() {
        ModelRegistry registry = new ModelRegistry();
        SystemModelService systemModels = mock(SystemModelService.class);
        DefaultChatGateway gateway = new DefaultChatGateway(registry, systemModels, messages());
        VastCortexBadRequestException ex = assertThrows(
                VastCortexBadRequestException.class,
                () -> gateway.runtimeFor(new ChatModelSelection("missing")));
        assertTrue(ex.getMessage().contains(SESSION_BOUND_HINT));
    }

    /** options 为 null 时不向请求注入 options 字段，正文照常返回。 */
    @Test
    void nullOptionsSkipsRequestOptions() {
        ChatClientChatStub stub = ChatClientChatStub.returning("ok");
        DefaultChatGateway gateway = gatewayWithChatClient(stub.chatClient);

        assertEquals("ok", gateway.callUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "p", null).content());
        assertEquals("ok", gateway.callSystemUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "s", "u", null).content());

        verify(stub.requestSpec, never()).options(any());
    }

    /** 带 options 时把 options 原样应用到出站请求；system + user 路径同样生效。 */
    @Test
    void optionsOverloadAppliesOptionsToRequest() {
        ChatClientChatStub stub = ChatClientChatStub.returning("ok");
        DefaultChatGateway gateway = gatewayWithChatClient(stub.chatClient);
        OpenAiChatOptions options = OpenAiChatOptions.builder().maxTokens(65536).build();

        assertEquals("ok", gateway.callUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "p", options).content());
        assertEquals("ok", gateway.callSystemUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "s", "u", options).content());

        verify(stub.requestSpec, times(2)).options(same(options));
    }

    /** Detailed 调用返回正文 + 上游 usage。 */
    @Test
    void detailedReturnsUsageWhenUpstreamProvidesIt() {
        ChatClientChatStub stub = ChatClientChatStub.returning("ok",
                new org.springframework.ai.chat.metadata.DefaultUsage(11, 7, 18));
        DefaultChatGateway gateway = gatewayWithChatClient(stub.chatClient);

        ChatCallResult userResult = gateway.callUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "p", null);
        assertEquals("ok", userResult.content());
        assertEquals(11, userResult.usage().getPromptTokens());
        assertEquals(7, userResult.usage().getCompletionTokens());
        assertEquals(18, userResult.usage().getTotalTokens());

        ChatCallResult systemResult = gateway.callSystemUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "s", "u", null);
        assertEquals("ok", systemResult.content());
        assertEquals(18, systemResult.usage().getTotalTokens());
    }

    /** 上游 200 但 choices 为空（内容审核类响应）：返回空正文 + 空 usage，不抛 NPE。 */
    @Test
    void detailedReturnsEmptyWhenUpstreamReturnsNoChoices() {
        ChatClientChatStub stub = ChatClientChatStub.returningEmptyResponse();
        DefaultChatGateway gateway = gatewayWithChatClient(stub.chatClient);

        ChatCallResult result = gateway.callUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "p", null);
        assertEquals("", result.content());
        assertTrue(result.usage().isEmpty());
    }

    /** 上游未返回 usage（框架 EmptyUsage）时 Detailed 结果 usage 为空，不记 0/0/0。 */
    @Test
    void detailedReturnsEmptyUsageWhenUpstreamOmitsIt() {
        ChatClientChatStub stub = ChatClientChatStub.returning("ok");
        DefaultChatGateway gateway = gatewayWithChatClient(stub.chatClient);

        ChatCallResult result = gateway.callUserDetailed(
                ChatModelSelection.SYSTEM_DEFAULT, "p", null);
        assertEquals("ok", result.content());
        assertTrue(result.usage().isEmpty());
    }

    /** mock ChatClient 调用链：prompt → (options) → user/system → call → chatResponse。 */
    private static final class ChatClientChatStub {
        final ChatClient chatClient;
        final ChatClient.ChatClientRequestSpec requestSpec;

        private ChatClientChatStub(ChatClient chatClient, ChatClient.ChatClientRequestSpec requestSpec) {
            this.chatClient = chatClient;
            this.requestSpec = requestSpec;
        }

        static ChatClientChatStub returning(String content) {
            return returning(content, null);
        }

        static ChatClientChatStub returningEmptyResponse() {
            ChatClient chatClient = mock(ChatClient.class);
            ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
            ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);
            when(chatClient.prompt()).thenReturn(requestSpec);
            when(requestSpec.options(any(ChatOptions.class))).thenReturn(requestSpec);
            when(requestSpec.user(anyString())).thenReturn(requestSpec);
            when(requestSpec.system(anyString())).thenReturn(requestSpec);
            when(requestSpec.call()).thenReturn(callSpec);
            when(callSpec.chatResponse()).thenReturn(
                    new org.springframework.ai.chat.model.ChatResponse(java.util.List.of()));
            return new ChatClientChatStub(chatClient, requestSpec);
        }

        static ChatClientChatStub returning(String content,
                                            org.springframework.ai.chat.metadata.Usage usage) {
            ChatClient chatClient = mock(ChatClient.class);
            ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class);
            ChatClient.CallResponseSpec callSpec = mock(ChatClient.CallResponseSpec.class);
            when(chatClient.prompt()).thenReturn(requestSpec);
            when(requestSpec.options(any(ChatOptions.class))).thenReturn(requestSpec);
            when(requestSpec.user(anyString())).thenReturn(requestSpec);
            when(requestSpec.system(anyString())).thenReturn(requestSpec);
            when(requestSpec.call()).thenReturn(callSpec);
            var generation = new org.springframework.ai.chat.model.Generation(
                    new org.springframework.ai.chat.messages.AssistantMessage(content));
            org.springframework.ai.chat.model.ChatResponse response;
            if (usage == null) {
                response = new org.springframework.ai.chat.model.ChatResponse(
                        java.util.List.of(generation));
            } else {
                var metadata = org.springframework.ai.chat.metadata.ChatResponseMetadata.builder()
                        .usage(usage)
                        .build();
                response = new org.springframework.ai.chat.model.ChatResponse(
                        java.util.List.of(generation), metadata);
            }
            when(callSpec.chatResponse()).thenReturn(response);
            return new ChatClientChatStub(chatClient, requestSpec);
        }
    }

    private static DefaultChatGateway gatewayWithChatClient(ChatClient chatClient) {
        ModelRegistry registry = new ModelRegistry();
        registry.register(new ChatRuntime("default-model", "default-model",
                mock(ChatModel.class), chatClient, enabled("default-model")));
        SystemModelService systemModels = mock(SystemModelService.class);
        when(systemModels.assigned(SystemModelAliases.DEFAULT))
                .thenReturn(Optional.of(enabled("default-model")));
        return new DefaultChatGateway(registry, systemModels, messages());
    }

    private static ModelConfig enabled(String id) {
        return config(id, ModelType.CHAT, true);
    }

    private static ModelConfig config(String id, ModelType type, boolean enabled) {
        ModelConfig cfg = new ModelConfig();
        cfg.setId(id);
        cfg.setName(id);
        cfg.setModelType(type);
        cfg.setEnabled(enabled);
        return cfg;
    }

    private static ChatRuntime runtime(String id, boolean enabled) {
        return new ChatRuntime(id, id, null, null, config(id, ModelType.CHAT, enabled));
    }
}
