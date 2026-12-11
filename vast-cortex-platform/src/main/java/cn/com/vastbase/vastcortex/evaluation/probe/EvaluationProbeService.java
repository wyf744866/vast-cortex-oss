package cn.com.vastbase.vastcortex.evaluation.probe;

import cn.com.vastbase.vastcortex.common.probe.EnabledConnectionProbeSweep;
import cn.com.vastbase.vastcortex.common.probe.model.ProbeAttempt;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeCasSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeAsyncSupport;
import cn.com.vastbase.vastcortex.common.probe.support.ProbeTimeouts;
import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;
import cn.com.vastbase.vastcortex.evaluation.entity.EvaluationConnectionRecord;
import cn.com.vastbase.vastcortex.evaluation.mapper.EvaluationConnectionMapper;
import cn.com.vastbase.vastcortex.llm.service.ConfigRevisionService;
import cn.com.vastbase.vastcortex.llm.service.LlmCryptoService;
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
 * 评测连接探活编排：去抖动写库，可用性翻转时 bump revision。
 */
@Service
public class EvaluationProbeService implements EnabledConnectionProbeSweep {

    private static final Logger log = LoggerFactory.getLogger(EvaluationProbeService.class);

    private static final String RESOURCE_LABEL = "evaluation";

    private final EvaluationConnectionMapper mapper;
    private final LlmCryptoService crypto;
    private final LangfuseEvaluationProbe probe;
    private final ConfigRevisionService configRevisionService;
    private final ThreadPoolTaskExecutor connectionProbeExecutor;
    private final AtomicBoolean sweepInFlight = new AtomicBoolean(false);

    public EvaluationProbeService(EvaluationConnectionMapper mapper,
                                  LlmCryptoService crypto,
                                  LangfuseEvaluationProbe probe,
                                  ConfigRevisionService configRevisionService,
                                  @Qualifier("connectionProbeExecutor")
                                  ThreadPoolTaskExecutor connectionProbeExecutor) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.probe = probe;
        this.configRevisionService = configRevisionService;
        this.connectionProbeExecutor = connectionProbeExecutor;
    }

    private Optional<EvaluationConnection> findById(String id) {
        EvaluationConnectionRecord row = mapper.selectById(id);
        return row == null ? Optional.empty() : Optional.of(row.toDomain(crypto));
    }

    public void probeOne(String id) {
        Optional<EvaluationConnection> found = findById(id);
        if (found.isEmpty()) {
            return;
        }
        probeLoaded(found.get());
    }

    private void probeLoaded(EvaluationConnection credentials) {
        Instant configUpdatedAt = credentials.getUpdatedAt();
        ProbeAttempt attempt = probe.probe(
                credentials.getBaseUrl(), credentials.getPublicKey(), credentials.getSecretKey());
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

    public void probeEnabledAll() {
        List<EvaluationConnection> rows = mapper.selectList(
                        Wrappers.<EvaluationConnectionRecord>lambdaQuery()
                                .eq(EvaluationConnectionRecord::isEnabled, true)
                                .orderByAsc(EvaluationConnectionRecord::getName))
                .stream().map(row -> row.toDomain(crypto)).toList();
        for (EvaluationConnection row : rows) {
            if (ProbeTimeouts.isWithinMinReprobeInterval(row.getLastProbeAt())) {
                continue;
            }
            try {
                probeLoaded(row);
            } catch (RuntimeException ex) {
                log.warn("evaluation probe failed for id={}: {}", row.getId(), ex.getMessage());
            }
        }
    }

    public void probeOneAsync(String id) {
        ProbeAsyncSupport.submit(connectionProbeExecutor, "evaluation-one:" + id, () -> probeOne(id));
    }

    @Override
    public void probeEnabledAllAsync() {
        ProbeAsyncSupport.submitExclusive(
                sweepInFlight, connectionProbeExecutor, "evaluation-all", this::probeEnabledAll);
    }
}
