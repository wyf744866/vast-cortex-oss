package cn.com.vastbase.vastcortex.probe;

import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.evaluation.probe.EvaluationProbeService;
import cn.com.vastbase.vastcortex.mcp.probe.RemoteMcpProbeService;
import cn.com.vastbase.vastcortex.rag.remote.probe.RemoteKnowledgeProbeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 低频定时探活：仅已启用知识 / 评测 / MCP；单项失败不拖垮整轮。
 */
@Component
public class ConnectionProbeScheduler {

    private static final Logger log = LoggerFactory.getLogger(ConnectionProbeScheduler.class);

    private final RemoteKnowledgeProbeService knowledgeProbeService;
    private final EvaluationProbeService evaluationProbeService;
    private final RemoteMcpProbeService mcpProbeService;

    public ConnectionProbeScheduler(RemoteKnowledgeProbeService knowledgeProbeService,
                                    EvaluationProbeService evaluationProbeService,
                                    RemoteMcpProbeService mcpProbeService) {
        this.knowledgeProbeService = knowledgeProbeService;
        this.evaluationProbeService = evaluationProbeService;
        this.mcpProbeService = mcpProbeService;
    }

    @Scheduled(fixedDelayString =
            "#{T(cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts).SCHEDULED_PROBE_INTERVAL.toMillis()}")
    public void probeEnabledConnections() {
        // 只投递到专用探活池，避免占满 Spring 默认单线程调度器
        log.debug("scheduled connection probe enqueue; interval={}",
                ProbeTimeouts.SCHEDULED_PROBE_INTERVAL);
        knowledgeProbeService.probeEnabledAllAsync();
        evaluationProbeService.probeEnabledAllAsync();
        mcpProbeService.probeEnabledAllAsync();
    }
}
