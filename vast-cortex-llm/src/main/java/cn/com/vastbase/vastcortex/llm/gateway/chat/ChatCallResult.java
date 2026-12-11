package cn.com.vastbase.vastcortex.llm.gateway.chat;

import cn.com.vastbase.vastcortex.llm.gateway.usage.TokenUsage;

/**
 * 进程内文本调用结果：正文 + 本次调用的 token usage（上游未返回时 usage 为空，不伪造数值）。
 */
public record ChatCallResult(String content, TokenUsage usage) {

    public ChatCallResult {
        if (content == null) {
            content = "";
        }
        usage = TokenUsage.orEmpty(usage);
    }
}
