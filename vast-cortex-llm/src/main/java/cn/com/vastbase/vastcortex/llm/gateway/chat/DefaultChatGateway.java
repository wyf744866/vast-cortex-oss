package cn.com.vastbase.vastcortex.llm.gateway.chat;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexCancelledException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexLLMUnavailableException;
import cn.com.vastbase.vastcortex.common.logging.BizLogs;
import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.service.SystemModelService;
import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import cn.com.vastbase.vastcortex.llm.model.ModelRuntime;
import cn.com.vastbase.vastcortex.llm.model.SystemModelAliases;
import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;
import cn.com.vastbase.vastcortex.llm.registry.ModelRegistry;
import cn.com.vastbase.vastcortex.llm.support.LlmFailureMessages;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 进程内对话：未指定选择时走系统模型 {@code default}；指定目录 id 时按候选门槛直选。
 */
@Component
public class DefaultChatGateway implements ChatGateway {

    private static final Logger log = LoggerFactory.getLogger(DefaultChatGateway.class);

    private final ModelRegistry registry;
    private final SystemModelService systemModelService;
    private final LlmFailureMessages llmFailureMessages;

    public DefaultChatGateway(ModelRegistry registry,
                              SystemModelService systemModelService,
                              LlmFailureMessages llmFailureMessages) {
        this.registry = registry;
        this.systemModelService = systemModelService;
        this.llmFailureMessages = llmFailureMessages;
    }

    @Override
    public boolean isEnabled() {
        return resolve() != null;
    }

    @Override
    public Optional<ChatRuntime> currentRuntime() {
        return runtimeFor(ChatModelSelection.SYSTEM_DEFAULT);
    }

    @Override
    public Optional<ChatModel> chatModel() {
        return chatModelFor(ChatModelSelection.SYSTEM_DEFAULT);
    }

    @Override
    public Optional<ChatRuntime> runtimeFor(ChatModelSelection selection) {
        return Optional.ofNullable(resolve(selection));
    }

    @Override
    public Optional<ChatModel> chatModelFor(ChatModelSelection selection) {
        ChatRuntime runtime = resolve(selection);
        if (runtime == null) {
            return Optional.empty();
        }
        return Optional.of(runtime.chatModel());
    }

    @Override
    public ChatCallResult callUserDetailed(ChatModelSelection selection, String prompt, ChatOptions options) {
        throwIfInterrupted("callUser");
        String safePrompt = StringUtils.defaultString(prompt);
        ChatRuntime runtime = requireRuntime(selection);
        long startMs = System.currentTimeMillis();
        if (log.isDebugEnabled()) {
            log.debug("llm callUser start: model_name={}, prompt=\n{}",
                    runtime.name(), safePrompt);
        }
        try {
            var requestSpec = runtime.chatClient().prompt();
            if (options != null) {
                requestSpec = requestSpec.options(options);
            }
            ChatResponse response = requestSpec
                    .user(safePrompt)
                    .call()
                    .chatResponse();
            throwIfInterrupted("callUser");
            ChatCallResult result = toCallResult(response);
            BizLogs.progress(log, "llm callUser done: model_name={}, prompt_chars={}, response_chars={}, cost_ms={}",
                    runtime.name(), safePrompt.length(), result.content().length(),
                    System.currentTimeMillis() - startMs);
            if (log.isDebugEnabled()) {
                log.debug("llm callUser response: model_name={}, content=\n{}",
                        runtime.name(), result.content());
            }
            return result;
        } catch (RuntimeException e) {
            if (isInterrupted(e)) {
                throw new VastCortexCancelledException("llm callUser");
            }
            log.error("llm callUser failed: model_name={}, prompt_chars={}, cost_ms={}, detail={}",
                    runtime.name(), safePrompt.length(),
                    System.currentTimeMillis() - startMs, llmFailureMessages.describe(e), e);
            throw e;
        }
    }

    @Override
    public ChatCallResult callSystemUserDetailed(ChatModelSelection selection, String systemPrompt, String userPrompt,
                                                 ChatOptions options) {
        throwIfInterrupted("callSystemUser");
        String safeSystem = StringUtils.defaultString(systemPrompt);
        String safeUser = StringUtils.defaultString(userPrompt);
        ChatRuntime runtime = requireRuntime(selection);
        long startMs = System.currentTimeMillis();
        if (log.isDebugEnabled()) {
            log.debug("llm callSystemUser start: model_name={}, system=\n{}\nuser=\n{}",
                    runtime.name(), safeSystem, safeUser);
        }
        try {
            var requestSpec = runtime.chatClient().prompt();
            if (options != null) {
                requestSpec = requestSpec.options(options);
            }
            ChatResponse response = requestSpec
                    .system(safeSystem)
                    .user(safeUser)
                    .call()
                    .chatResponse();
            throwIfInterrupted("callSystemUser");
            ChatCallResult result = toCallResult(response);
            BizLogs.progress(log, "llm callSystemUser done: model_name={}, system_chars={}, user_chars={}, response_chars={}, cost_ms={}",
                    runtime.name(), safeSystem.length(), safeUser.length(), result.content().length(),
                    System.currentTimeMillis() - startMs);
            if (log.isDebugEnabled()) {
                log.debug("llm callSystemUser response: model_name={}, content=\n{}",
                        runtime.name(), result.content());
            }
            return result;
        } catch (RuntimeException e) {
            if (isInterrupted(e)) {
                throw new VastCortexCancelledException("llm callSystemUser");
            }
            log.error("llm callSystemUser failed: model_name={}, system_chars={}, user_chars={}, cost_ms={}, detail={}",
                    runtime.name(), safeSystem.length(), safeUser.length(),
                    System.currentTimeMillis() - startMs, llmFailureMessages.describe(e), e);
            throw e;
        }
    }

    /** ChatResponse → 正文 + usage；结构缺失时正文为空、usage 为空（不伪造数值）。 */
    private static ChatCallResult toCallResult(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return new ChatCallResult("", TokenUsage.empty());
        }
        String content = StringUtils.defaultString(response.getResult().getOutput().getText());
        TokenUsage usage = TokenUsage.empty();
        if (response.getMetadata() != null) {
            usage = TokenUsage.fromSpringUsage(response.getMetadata().getUsage());
        }
        return new ChatCallResult(content, usage);
    }

    private static void throwIfInterrupted(String op) {
        if (Thread.currentThread().isInterrupted()) {
            throw new VastCortexCancelledException("llm " + op);
        }
    }

    private static boolean isInterrupted(Throwable error) {
        Throwable cursor = error;
        while (cursor != null) {
            if (cursor instanceof InterruptedException) {
                return true;
            }
            // SocketTimeoutException 继承 InterruptedIOException，读超时不能当取消（对齐 ConvertCancelSupport）
            if (cursor instanceof java.io.InterruptedIOException
                    && !(cursor instanceof java.net.SocketTimeoutException)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return Thread.currentThread().isInterrupted();
    }

    /**
     * 别名 {@code default} 解析路径：逻辑保持原样，未指定选择时走此分支。
     */
    private ChatRuntime resolve() {
        Optional<ModelConfig> assignedOpt = systemModelService.assigned(SystemModelAliases.DEFAULT);
        if (assignedOpt.isEmpty()) {
            return null;
        }
        ModelConfig assigned = assignedOpt.get();
        if (!assigned.isEnabled()) {
            return null;
        }
        ModelRuntime found = registry.findById(assigned.getId());
        if (found instanceof ChatRuntime chat) {
            return chat;
        }
        return null;
    }

    private ChatRuntime resolve(ChatModelSelection selection) {
        ChatModelSelection safe = selection == null ? ChatModelSelection.SYSTEM_DEFAULT : selection;
        if (safe.isSystemDefault()) {
            return resolve();
        }
        ModelRuntime found = registry.findById(safe.modelId());
        if (!(found instanceof ChatRuntime chat)) {
            throw new VastCortexBadRequestException(
                    ChatModelSelection.SESSION_BOUND_UNAVAILABLE_MESSAGE);
        }
        ModelConfig snap = chat.configSnapshot();
        if (snap != null && !snap.isEnabled()) {
            throw new VastCortexBadRequestException(
                    ChatModelSelection.SESSION_BOUND_UNAVAILABLE_MESSAGE);
        }
        return chat;
    }

    private ChatRuntime requireRuntime(ChatModelSelection selection) {
        ChatRuntime runtime = resolve(selection);
        if (runtime == null) {
            throw new VastCortexLLMUnavailableException();
        }
        return runtime;
    }
}
