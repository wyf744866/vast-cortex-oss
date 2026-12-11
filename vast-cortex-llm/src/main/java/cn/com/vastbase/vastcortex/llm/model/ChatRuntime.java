package cn.com.vastbase.vastcortex.llm.model;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;

/**
 * 不可变 chat 运行时：由同一份 {@link ModelConfig} 同源构建的 Spring AI {@link ChatModel} 与 {@link ChatClient}。
 * 系统模型 default 换绑时原子替换该引用；进行中的调用持有进入时取得的快照。
 */
public record ChatRuntime(
        String modelId,
        String name,
        ChatModel chatModel,
        ChatClient chatClient,
        ModelConfig configSnapshot) implements ModelRuntime {
}
