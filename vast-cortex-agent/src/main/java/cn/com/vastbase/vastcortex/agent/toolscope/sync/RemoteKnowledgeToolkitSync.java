package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.definition.AgentKnowledgeConstants;
import cn.com.vastbase.vastcortex.agent.tool.remote.RemoteKnowledgeSearchTool;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeRetrieveService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import io.agentscope.core.tool.ToolGroupScope;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 启动时在共享 Toolkit 注册 {@code remote_knowledge} 组与 {@code search_remote_knowledge}。
 */
@Component
public class RemoteKnowledgeToolkitSync {

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeToolkitSync.class);

    private final RemoteKnowledgeRetrieveService retrieveService;
    private final RemoteKnowledgeService remoteKnowledgeService;

    public RemoteKnowledgeToolkitSync(
            RemoteKnowledgeRetrieveService retrieveService,
            RemoteKnowledgeService remoteKnowledgeService) {
        this.retrieveService = retrieveService;
        this.remoteKnowledgeService = remoteKnowledgeService;
    }

    public synchronized void sync(Toolkit toolkit) {
        if (toolkit == null) {
            return;
        }
        String groupName = AgentKnowledgeConstants.REMOTE_KNOWLEDGE_GROUP;
        if (toolkit.getToolGroup(groupName) == null) {
            toolkit.createToolGroup(
                    groupName,
                    "Remote knowledge search",
                    false,
                    ToolGroupScope.EXTERNAL);
        }
        String toolName = AgentKnowledgeConstants.SEARCH_REMOTE_KNOWLEDGE_TOOL;
        if (toolkit.getTool(toolName) == null) {
            RemoteKnowledgeSearchTool tool =
                    new RemoteKnowledgeSearchTool(retrieveService, remoteKnowledgeService);
            toolkit.registration().agentTool(tool).group(groupName).apply();
            log.info("Registered remote knowledge tool {}", toolName);
        }
    }
}
