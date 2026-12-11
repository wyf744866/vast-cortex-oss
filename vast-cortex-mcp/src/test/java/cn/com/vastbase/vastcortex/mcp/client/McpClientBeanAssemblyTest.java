package cn.com.vastbase.vastcortex.mcp.client;

import cn.com.vastbase.vastcortex.mcp.probe.McpProbeClient;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * 门面仍是单构造器组件。这里只拉起这两个 bean，确认扫描能装上；
 * 不启动整个 bootstrap（要数据库，且 SandboxExecutor / McpProbeClient 的注入点没变）。
 */
class McpClientBeanAssemblyTest {

    @Test
    void mcpClientAndProbeClientStartInContext() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(McpClient.class, McpProbeClient.class);
            context.refresh();

            McpClient client = context.getBean(McpClient.class);
            McpProbeClient probe = context.getBean(McpProbeClient.class);

            assertNotNull(client);
            assertNotNull(probe);
            assertSame(client, context.getBean(McpClient.class));
        }
    }
}
