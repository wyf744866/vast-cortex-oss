package cn.com.vastbase.vastcortex.rag.remote.probe;

import cn.com.vastbase.vastcortex.common.probe.EnabledConnectionProbeSweep;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeStatus;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeCasSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeAsyncSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapter;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnsupportedTypeException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.entity.RemoteKnowledgeConnectionRecord;
import cn.com.vastbase.vastcortex.rag.remote.mapper.RemoteKnowledgeConnectionMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 远程知识探活编排：按类型经注册表分发；去抖动写库，可用性翻转时 bump revision。
 */
@Service
public class RemoteKnowledgeProbeService implements EnabledConnectionProbeSweep {

    private static final Logger log = LoggerFactory.getLogger(RemoteKnowledgeProbeService.class);

    private static final String RESOURCE_LABEL = "knowledge";

    private final RemoteKnowledgeConnectionMapper mapper;
    private final LlmCryptoService crypto;
    private final RemoteKnowledgeAdapterRegistry adapterRegistry;
    private final ConfigRevisionService configRevisionService;
    private final ThreadPoolTaskExecutor connectionProbeExecutor;
    private final AtomicBoolean sweepInFlight = new AtomicBoolean(false);

    public RemoteKnowledgeProbeService(RemoteKnowledgeConnectionMapper mapper,
                                       LlmCryptoService crypto,
                                       RemoteKnowledgeAdapterRegistry adapterRegistry,
                                       ConfigRevisionService configRevisionService,
                                       @Qualifier("connectionProbeExecutor")
                                       ThreadPoolTaskExecutor connectionProbeExecutor) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.adapterRegistry = adapterRegistry;
        this.configRevisionService = configRevisionService;
        this.connectionProbeExecutor = connectionProbeExecutor;
    }

    private Optional<RemoteKnowledgeConnection> findById(String id) {
        RemoteKnowledgeConnectionRecord row = mapper.selectById(id);
        return row == null ? Optional.empty() : Optional.of(row.toDomain(crypto));
    }

    public void probeOne(String id) {
        Optional<RemoteKnowledgeConnection> found = findById(id);
        if (found.isEmpty()) {
            return;
        }
        probeLoaded(found.get());
    }

    private void probeLoaded(RemoteKnowledgeConnection credentials) {
        Instant configUpdatedAt = credentials.getUpdatedAt();
        ProbeAttempt attempt = dispatchProbe(credentials);
        ProbeCasSupport.writeWithCas(
                credentials.getId(),
                credentials,
                configUpdatedAt,
                attempt,
                true,
                this::findById,
                (id, expectedFailures, expectedUpdatedAt, decision) ->
                        mapper.updateProbeCas(id, expectedFailures, expectedUpdatedAt, decision) > 0,
                configRevisionService::incrementFromProbe,
                log,
                RESOURCE_LABEL);
    }

    private ProbeAttempt dispatchProbe(RemoteKnowledgeConnection connection) {
        try {
            RemoteKnowledgeAdapter adapter = adapterRegistry.get(connection.getType());
            return adapter.probe(connection);
        } catch (RemoteKnowledgeUnsupportedTypeException e) {
            return ProbeAttempt.failure(ProbeStatus.BAD_RESPONSE, e.getMessage());
        }
    }

    public void probeEnabledAll() {
        List<RemoteKnowledgeConnectionRecord> records = mapper.selectList(
                Wrappers.<RemoteKnowledgeConnectionRecord>lambdaQuery()
                        .eq(RemoteKnowledgeConnectionRecord::isEnabled, true)
                        .orderByAsc(RemoteKnowledgeConnectionRecord::getName));
        List<RemoteKnowledgeConnection> rows = new ArrayList<>(records.size());
        for (RemoteKnowledgeConnectionRecord record : records) {
            rows.add(record.toDomain(crypto));
        }
        for (RemoteKnowledgeConnection row : rows) {
            if (ProbeTimeouts.isWithinMinReprobeInterval(row.getLastProbeAt())) {
                continue;
            }
            try {
                probeLoaded(row);
            } catch (RuntimeException ex) {
                log.warn("knowledge probe failed for id={}: {}", row.getId(), ex.getMessage());
            }
        }
    }

    public void probeOneAsync(String id) {
        ProbeAsyncSupport.submit(connectionProbeExecutor, "knowledge-one:" + id, () -> probeOne(id));
    }

    @Override
    public void probeEnabledAllAsync() {
        ProbeAsyncSupport.submitExclusive(
                sweepInFlight, connectionProbeExecutor, "knowledge-all", this::probeEnabledAll);
    }
}
