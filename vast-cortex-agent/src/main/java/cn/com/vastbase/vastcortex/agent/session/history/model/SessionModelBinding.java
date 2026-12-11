package cn.com.vastbase.vastcortex.agent.session.history.model;

/**
 * 已存在会话的当前模型选用。{@code modelId} 为 null/空表示跟随系统别名 {@code default}。
 */
public record SessionModelBinding(String modelId) {
}
