package cn.com.vastbase.vastcortex.mcp.probe;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.mcp.client.McpClient;
import cn.com.vastbase.vastcortex.mcp.client.exception.McpClientException;
import cn.com.vastbase.vastcortex.mcp.client.support.McpSdkExceptionTranslator;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 最小 MCP 探针：委托 {@link McpClient#listTools}。
 * 每次探活由门面新建并关闭官方 SDK client。
 * protocol=http → Streamable HTTP；protocol=sse → SSE。失败不改登记 status。
 */
@Component
public class McpProbeClient {

    private static final Logger log = LoggerFactory.getLogger(McpProbeClient.class);

    /** 摘要最多收录的工具条数。 */
    static final int SUMMARY_MAX_TOOLS = 50;

    private final McpClient mcpClient;

    public McpProbeClient(McpClient mcpClient) {
        this.mcpClient = mcpClient;
    }

    public ProbeAttempt probe(RemoteMcpEndpoint endpoint) {
        if (endpoint == null || endpoint.getEndpoint() == null || endpoint.getEndpoint().isBlank()) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, "endpoint is blank");
        }
        try {
            Object result = mcpClient.listTools(endpoint);
            return toToolsAttempt(result);
        } catch (McpClientException e) {
            return e.getProbeAttempt();
        } catch (VastCortexBadRequestException e) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, e.getMessage());
        } catch (IllegalArgumentException e) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "invalid endpoint url");
        } catch (RuntimeException e) {
            return McpSdkExceptionTranslator.toProbeAttempt(e, 0);
        }
    }

    private ProbeAttempt toToolsAttempt(Object result) {
        if (result == null) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "tools/list missing result");
        }
        if (!(result instanceof Map<?, ?> resultMap)) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "tools/list result not object");
        }
        Object toolsObj = resultMap.get("tools");
        if (toolsObj == null) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "tools/list missing tools");
        }
        if (!(toolsObj instanceof List<?> toolsList)) {
            return ProbeAttempt.failure(ProbeStatus.UNVERIFIED, "tools/list tools not array");
        }

        McpProbeSummary summary = new McpProbeSummary();
        List<McpProbeSummary.ToolItem> items = new ArrayList<>();
        int count = 0;
        for (Object entry : toolsList) {
            if (count >= SUMMARY_MAX_TOOLS) {
                break;
            }
            if (!(entry instanceof Map<?, ?> map)) {
                continue;
            }
            Object nameObj = map.get("name");
            if (nameObj == null) {
                continue;
            }
            String name = nameObj.toString();
            String description = null;
            Object descObj = map.get("description");
            if (descObj != null) {
                description = descObj.toString();
            }
            items.add(new McpProbeSummary.ToolItem(name, description));
            count++;
        }
        summary.setTools(items);
        summary.setTotal(toolsList.size());
        log.debug("mcp probe ok: tools={}", summary.getTotal());
        return ProbeAttempt.ok(JsonUtils.toJson(summary));
    }
}
