package cn.com.vastbase.vastcortex.llm.gateway.chat;

import cn.com.vastbase.vastcortex.llm.model.ChatRuntime;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

import java.util.Optional;

/**
 * Chat 运行时网关。未指定选择时走系统模型 {@code default}；
 * 进程内调用方可经 {@link ChatModelSelection} 按目录 id 直选。
 * <p>
 * 文本调用只有 Detailed 一组 API（正文 + token usage）：不保留只返字符串的变体，
 * 避免调用方绕过 usage 观测静默丢 token。
 */
public interface ChatGateway {

    /** 系统模型 default 已指定且可用（无后台健康巡检）。 */
    boolean isEnabled();

    /** 取 default 别名当前指定的运行时；未指定或模型不可用时为空。 */
    Optional<ChatRuntime> currentRuntime();

    Optional<ChatModel> chatModel();

    /** 按选择解析运行时；未指定时等价于 {@link #currentRuntime()}。 */
    Optional<ChatRuntime> runtimeFor(ChatModelSelection selection);

    /** 按选择解析 {@link ChatModel}；未指定时等价于 {@link #chatModel()}。 */
    Optional<ChatModel> chatModelFor(ChatModelSelection selection);

    /**
     * 带请求级 options 的 user-only 调用，返回正文 + token usage；
     * options 为 null 时不注入请求级参数。上游未返回 usage 时结果中的 usage 为空（不伪造数值）。
     * 选择不可用时抛 {@code VastCortexBadRequestException}（目录直选）
     * 或 {@code VastCortexLLMUnavailableException}（跟随 default）。
     */
    ChatCallResult callUserDetailed(ChatModelSelection selection, String prompt, ChatOptions options);

    /**
     * 带请求级 options 的 system + user 调用，返回正文 + token usage；
     * 其余语义同 {@link #callUserDetailed(ChatModelSelection, String, ChatOptions)}。
     */
    ChatCallResult callSystemUserDetailed(ChatModelSelection selection, String systemPrompt, String userPrompt, ChatOptions options);
}
