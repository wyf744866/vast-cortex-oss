package cn.com.vastbase.vastcortex.rag.vector.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexRagException;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexSnapshot;
import cn.com.vastbase.vastcortex.rag.vector.model.VectorIndexStatus;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 进程内向量索引状态持有者：按 {@link CorpusKey} 各持一份快照。
 */
@Component
public class VectorIndexStateHolder {

    private final ConcurrentHashMap<CorpusKey, AtomicReference<VectorIndexSnapshot>> snapshots =
            new ConcurrentHashMap<>();

    public void ensureRegistered(CorpusKey corpusKey) {
        slot(corpusKey);
    }

    public VectorIndexSnapshot snapshot(CorpusKey corpusKey) {
        return slot(corpusKey).get();
    }

    public void update(CorpusKey corpusKey, VectorIndexSnapshot next) {
        slot(corpusKey).set(next);
    }

    public Map<CorpusKey, VectorIndexSnapshot> snapshotAll() {
        ConcurrentHashMap<CorpusKey, VectorIndexSnapshot> copy = new ConcurrentHashMap<>();
        snapshots.forEach((key, ref) -> copy.put(key, ref.get()));
        return Collections.unmodifiableMap(copy);
    }

    public void remove(CorpusKey corpusKey) {
        if (corpusKey == null) {
            return;
        }
        snapshots.remove(corpusKey);
    }

    private AtomicReference<VectorIndexSnapshot> slot(CorpusKey corpusKey) {
        if (corpusKey == null) {
            throw new VastCortexRagException("corpus key is required");
        }
        return snapshots.computeIfAbsent(corpusKey, k -> new AtomicReference<>(emptySnapshot()));
    }

    private static VectorIndexSnapshot emptySnapshot() {
        return new VectorIndexSnapshot(VectorIndexStatus.EMPTY, "", "", null, "", System.currentTimeMillis());
    }
}
