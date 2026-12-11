package cn.com.vastbase.vastcortex.mcp.probe;

import cn.com.vastbase.vastcortex.common.probe.EnabledConnectionProbeSweep;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeCasSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeAsyncSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.mcp.model.RemoteMcpEndpoint;
import cn.com.vastbase.vastcortex.mcp.entity.RemoteMcpEndpointRecord;
import cn.com.vastbase.vastcortex.mcp.mapper.RemoteMcpEndpointMapper;
import cn.com.vastbase.vastcortex.mcp.support.McpDefaults;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MCP 探活编排：gateRuntime=false，不 bump revision，不改 status。
 */
@Service
public class RemoteMcpProbeService implements EnabledConnectionProbeSweep {

    private static final Logger log = LoggerFactory.getLogger(RemoteMcpProbeService.class);

    private static final String RESOURCE_LABEL = "mcp";

    private final RemoteMcpEndpointMapper mapper;
    private final LlmCryptoService crypto;
    private final McpProbeClient probeClient;
    private final ThreadPoolTaskExecutor connectionProbeExecutor;
    private final AtomicBoolean sweepInFlight = new AtomicBoolean(false);

    public RemoteMcpProbeService(RemoteMcpEndpointMapper mapper,
                                 LlmCryptoService crypto,
                                 McpProbeClient probeClient,
                                 @Qualifier("connectionProbeExecutor")
                                 ThreadPoolTaskExecutor connectionProbeExecutor) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.probeClient = probeClient;
        this.connectionProbeExecutor = connectionProbeExecutor;
    }

    private Optional<RemoteMcpEndpoint> findById(String id) {
        RemoteMcpEndpointRecord row = mapper.selectById(id);
        return row == null ? Optional.empty() : Optional.of(row.toDomain(crypto));
    }

    public void probeOne(String id) {
        Optional<RemoteMcpEndpoint> found = findById(id);
        if (found.isEmpty()) {
            return;
        }
        probeLoaded(found.get());
    }

    private void probeLoaded(RemoteMcpEndpoint credentials) {
        Instant configUpdatedAt = credentials.getUpdatedAt();
        ProbeAttempt attempt = probeClient.probe(credentials);
        ProbeCasSupport.writeWithCas(
                credentials.getId(),
                credentials,
                configUpdatedAt,
                attempt,
                false,
                this::findById,
                (id, expectedFailures, expectedUpdatedAt, decision) ->
                        mapper.updateProbeCas(id, expectedFailures, expectedUpdatedAt, decision) > 0,
                null,
                log,
                RESOURCE_LABEL);
    }

    public void probeEnabledAll() {
        List<RemoteMcpEndpoint> rows = mapper.selectList(
                        Wrappers.<RemoteMcpEndpointRecord>lambdaQuery()
                                .eq(RemoteMcpEndpointRecord::getStatus, McpDefaults.STATUS_ENABLED)
                                .orderByAsc(RemoteMcpEndpointRecord::getName))
                .stream().map(row -> row.toDomain(crypto)).toList();
        for (RemoteMcpEndpoint row : rows) {
            if (ProbeTimeouts.isWithinMinReprobeInterval(row.getLastProbeAt())) {
                continue;
            }
            try {
                probeLoaded(row);
            } catch (RuntimeException ex) {
                log.warn("mcp probe failed for id={}: {}", row.getId(), ex.getMessage());
            }
        }
    }

    public void probeOneAsync(String id) {
        ProbeAsyncSupport.submit(connectionProbeExecutor, "mcp-one:" + id, () -> probeOne(id));
    }

    @Override
    public void probeEnabledAllAsync() {
        ProbeAsyncSupport.submitExclusive(
                sweepInFlight, connectionProbeExecutor, "mcp-all", this::probeEnabledAll);
    }
}
