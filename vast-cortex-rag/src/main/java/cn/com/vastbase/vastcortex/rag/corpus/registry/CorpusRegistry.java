package cn.com.vastbase.vastcortex.rag.corpus.registry;

import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.service.CorpusDefinitionService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行时内存注册表：启动时从 DB 加载，运行期由管理面 API 增删改后 {@link #reload()}。
 */
@Component
public class CorpusRegistry {

    private final CorpusDefinitionService repository;
    private final ApplicationEventPublisher eventPublisher;
    private final Map<CorpusKey, CorpusDefinition> byKey = new ConcurrentHashMap<>();

    public CorpusRegistry(
            CorpusDefinitionService repository,
            ApplicationEventPublisher eventPublisher) {
        this.repository = repository;
        this.eventPublisher = eventPublisher;
    }

    public void reload() {
        byKey.clear();
        for (CorpusDefinition definition : repository.findAll()) {
            byKey.put(definition.key(), definition);
        }
    }

    public List<CorpusDefinition> listAll() {
        List<CorpusDefinition> out = new ArrayList<>(byKey.values());
        out.sort((a, b) -> a.key().compareTo(b.key()));
        return List.copyOf(out);
    }

    public List<CorpusDefinition> listEnabled() {
        List<CorpusDefinition> out = new ArrayList<>();
        for (CorpusDefinition definition : byKey.values()) {
            if (definition.enabled()) {
                out.add(definition);
            }
        }
        out.sort((a, b) -> a.key().compareTo(b.key()));
        return List.copyOf(out);
    }

    public Optional<CorpusDefinition> find(CorpusKey key) {
        return Optional.ofNullable(byKey.get(key));
    }

    public void upsert(CorpusDefinition definition) {
        CorpusDefinition previous = byKey.get(definition.key());
        repository.upsert(definition);
        byKey.put(definition.key(), definition);
        CorpusRegistryChangeType changeType = resolveUpsertChangeType(previous, definition);
        if (changeType != null) {
            eventPublisher.publishEvent(new CorpusRegistryChangedEvent(definition.key(), changeType));
        }
    }

    /** 将全部语料标为待重建；已是 stale 的跳过。返回新置位条数。 */
    public int markAllIndexStale() {
        int marked = 0;
        for (CorpusDefinition definition : listAll()) {
            if (definition.indexStale()) {
                continue;
            }
            upsert(definition.withIndexStale(true));
            marked += 1;
        }
        return marked;
    }

    public void remove(CorpusKey key) {
        CorpusDefinition previous = byKey.get(key);
        repository.delete(key);
        byKey.remove(key);
        if (previous != null && previous.enabled()) {
            eventPublisher.publishEvent(new CorpusRegistryChangedEvent(key, CorpusRegistryChangeType.DELETED));
        }
    }

    private static CorpusRegistryChangeType resolveUpsertChangeType(
            CorpusDefinition previous, CorpusDefinition next) {
        if (previous == null) {
            if (next.enabled()) {
                return CorpusRegistryChangeType.CREATED;
            }
            return null;
        }
        if (previous.enabled() == next.enabled()) {
            return null;
        }
        if (next.enabled()) {
            return CorpusRegistryChangeType.ENABLED;
        }
        return CorpusRegistryChangeType.DISABLED;
    }
}
