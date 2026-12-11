package cn.com.vastbase.vastcortex.rag.admin.service.impl;

import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.bundled.BundledCorpusKeys;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.support.VectorIndexStateHolder;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link RagIndexAdminServiceImpl}：D10 顶层聚合规则。
 */
class RagIndexAdminServiceImplTest {

    @Test
    void aggregateNoContributingCorporaIsReady() {
        assertEquals(VectorIndexStatus.READY, RagIndexAdminServiceImpl.aggregateStatus(List.of()));
        assertEquals(VectorIndexStatus.READY, RagIndexAdminServiceImpl.aggregateStatus(snapshots(
                VectorIndexStatus.EMPTY, VectorIndexStatus.EMPTY)));
    }

    @Test
    void aggregateAnyFailedWins() {
        assertEquals(VectorIndexStatus.FAILED, RagIndexAdminServiceImpl.aggregateStatus(snapshots(
                VectorIndexStatus.READY, VectorIndexStatus.FAILED)));
    }

    @Test
    void aggregateBuildingWhenMixedReadyBuilding() {
        assertEquals(VectorIndexStatus.BUILDING, RagIndexAdminServiceImpl.aggregateStatus(snapshots(
                VectorIndexStatus.READY, VectorIndexStatus.BUILDING)));
    }

    @Test
    void aggregateAllReadyContributing() {
        assertEquals(VectorIndexStatus.READY, RagIndexAdminServiceImpl.aggregateStatus(snapshots(
                VectorIndexStatus.READY, VectorIndexStatus.READY)));
    }

    @Test
    void aggregateDegradedWhenMixedNonBuilding() {
        assertEquals(VectorIndexStatus.DEGRADED, RagIndexAdminServiceImpl.aggregateStatus(snapshots(
                VectorIndexStatus.READY, VectorIndexStatus.DEGRADED)));
    }

    @Test
    void statusReturnsD10View() {
        CorpusDefinition rule = bundled(BundledCorpusKeys.RULE, "convert-rule", 1);
        CorpusDefinition manual = bundled(BundledCorpusKeys.MANUAL, "manual", 1);

        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(rule, manual));

        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        holder.update(BundledCorpusKeys.RULE, snap(VectorIndexStatus.READY, "rulehash"));
        holder.update(BundledCorpusKeys.MANUAL, snap(VectorIndexStatus.BUILDING, "manualhash"));

        RagIndexAdminServiceImpl service = new RagIndexAdminServiceImpl(registry, holder);
        assertEquals(VectorIndexStatus.BUILDING, service.status().status());
    }

    @Test
    void disabledCorpusExcludedFromAggregate() {
        CorpusDefinition manual = bundled(BundledCorpusKeys.MANUAL, "manual", 1);
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(manual));

        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        holder.update(BundledCorpusKeys.MANUAL, snap(VectorIndexStatus.FAILED, "manualhash"));
        holder.update(BundledCorpusKeys.RULE, snap(VectorIndexStatus.FAILED, "rulehash"));

        RagIndexAdminServiceImpl service = new RagIndexAdminServiceImpl(registry, holder);
        assertEquals(VectorIndexStatus.FAILED, service.status().status());

        when(registry.listEnabled()).thenReturn(List.of());
        assertEquals(VectorIndexStatus.READY, service.status().status());
    }

    @Test
    void zeroDocumentCountExcludedFromAggregate() {
        CorpusDefinition emptyManaged = bundled(CorpusKey.of("demo_kb"), "demo_kb", 0);
        CorpusDefinition manual = bundled(BundledCorpusKeys.MANUAL, "manual", 2);
        CorpusRegistry registry = mock(CorpusRegistry.class);
        when(registry.listEnabled()).thenReturn(List.of(emptyManaged, manual));

        VectorIndexStateHolder holder = new VectorIndexStateHolder();
        holder.update(CorpusKey.of("demo_kb"), snap(VectorIndexStatus.FAILED, "demohash"));
        holder.update(BundledCorpusKeys.MANUAL, snap(VectorIndexStatus.READY, "manualhash"));

        RagIndexAdminServiceImpl service = new RagIndexAdminServiceImpl(registry, holder);
        assertEquals(VectorIndexStatus.READY, service.status().status());
    }

    private static List<VectorIndexSnapshot> snapshots(VectorIndexStatus rule, VectorIndexStatus manual) {
        VectorIndexSnapshot ruleSnap = snap(rule, "r");
        VectorIndexSnapshot manualSnap = snap(manual, "m");
        List<VectorIndexSnapshot> out = new ArrayList<>();
        if (rule != VectorIndexStatus.EMPTY) {
            out.add(ruleSnap);
        }
        if (manual != VectorIndexStatus.EMPTY) {
            out.add(manualSnap);
        }
        return List.copyOf(out);
    }

    private static CorpusDefinition bundled(CorpusKey key, String directoryName, int documentCount) {
        return new CorpusDefinition(
                key,
                key.value(),
                "",
                CorpusOrigin.BUNDLED,
                directoryName,
                List.of(),
                ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN),
                0,
                documentCount,
                true,
                false);
    }

    private static VectorIndexSnapshot snap(VectorIndexStatus status, String hash) {
        return new VectorIndexSnapshot(status, hash, "emb", 8, "msg", 1L);
    }
}
