package cn.com.vastbase.vastcortex.agent.skill;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.common.entity.RuntimeSetting;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.mapper.RuntimeSettingMapper;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusOrigin;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 测一测 knowledge-qa 检索范围：读写 {@code knowledge.qa}，计算生效语料集合。
 * 不影响带编排快照的会话。
 */
@Service
public class KnowledgeQaScopeService {

    public static final String SCOPE = "knowledge.qa";

    public static final boolean KNOWLEDGE_QA_DEFAULT_AUTO_MANAGED = true;

    public static final List<String> KNOWLEDGE_QA_DEFAULT_CORPORA = List.of("manual");

    private final RuntimeSettingMapper mapper;
    private final CorpusRegistry corpusRegistry;

    public KnowledgeQaScopeService(RuntimeSettingMapper mapper, CorpusRegistry corpusRegistry) {
        this.mapper = mapper;
        this.corpusRegistry = corpusRegistry;
    }

    public KnowledgeQaScopeView get() {
        Stored stored = readStored();
        List<String> effective = List.copyOf(resolveEffectiveKeys(stored.scope()));
        return new KnowledgeQaScopeView(stored.scope(), stored.defaulted(), effective);
    }

    public KnowledgeQaScopeView save(KnowledgeQaScope incoming) {
        if (incoming == null) {
            throw new VastCortexBadRequestException("knowledge.qa body is required");
        }
        List<String> corpora = normalizeCorpora(incoming.getCorpora());
        for (String key : corpora) {
            requireEnabledCorpus(key);
        }
        KnowledgeQaScope toStore = new KnowledgeQaScope(incoming.isAutoManaged(), corpora);
        writeScope(toStore);
        List<String> effective = List.copyOf(resolveEffectiveKeys(toStore));
        return new KnowledgeQaScopeView(toStore, false, effective);
    }

    /** 当前生效的语料 key（enabled ∩ 配置）。 */
    public Set<String> resolveEffectiveKeys() {
        return resolveEffectiveKeys(readStored().scope());
    }

    public boolean allowsCorpus(String corpusKey) {
        if (corpusKey == null || corpusKey.isBlank()) {
            return false;
        }
        return resolveEffectiveKeys().contains(corpusKey.trim());
    }

    private Set<String> resolveEffectiveKeys(KnowledgeQaScope scope) {
        Set<String> out = new LinkedHashSet<>();
        for (String key : scope.getCorpora()) {
            if (isEnabledCorpus(key)) {
                out.add(key);
            }
        }
        if (scope.isAutoManaged()) {
            for (CorpusDefinition definition : corpusRegistry.listEnabled()) {
                if (definition.origin() == CorpusOrigin.MANAGED) {
                    out.add(definition.key().value());
                }
            }
        }
        return out;
    }

    private Stored readStored() {
        RuntimeSetting row = mapper.selectById(SCOPE);
        if (row == null || row.getValue() == null || row.getValue().isBlank()) {
            return new Stored(defaults(), true);
        }
        KnowledgeQaScope parsed = JsonUtils.fromJson(row.getValue(), KnowledgeQaScope.class);
        if (parsed == null) {
            return new Stored(defaults(), true);
        }
        List<String> corpora = parsed.getCorpora() == null
                ? List.of()
                : normalizeCorpora(parsed.getCorpora());
        return new Stored(new KnowledgeQaScope(parsed.isAutoManaged(), corpora), false);
    }

    private void writeScope(KnowledgeQaScope scope) {
        RuntimeSetting row = new RuntimeSetting();
        row.setScope(SCOPE);
        row.setValue(JsonUtils.toJson(scope));
        row.setUpdatedAt(Instant.now());
        int updated = mapper.updateById(row);
        if (updated == 0) {
            try {
                mapper.insert(row);
            } catch (DuplicateKeyException e) {
                mapper.updateById(row);
            }
        }
    }

    private void requireEnabledCorpus(String key) {
        if (!isEnabledCorpus(key)) {
            throw new VastCortexBadRequestException("unknown or disabled corpus: " + key);
        }
    }

    private boolean isEnabledCorpus(String key) {
        try {
            return corpusRegistry.find(CorpusKey.of(key))
                    .filter(CorpusDefinition::enabled)
                    .isPresent();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static List<String> normalizeCorpora(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String item : raw) {
            String key = item == null ? "" : item.trim();
            if (key.isEmpty()) {
                throw new VastCortexBadRequestException("knowledge.qa corpora item must not be blank");
            }
            if (!out.contains(key)) {
                out.add(key);
            }
        }
        if (out.size() > AgentDefinitionConstants.KNOWLEDGES_LOCAL_MAX_ITEMS) {
            throw new VastCortexBadRequestException(
                    "knowledge.qa corpora exceeds " + AgentDefinitionConstants.KNOWLEDGES_LOCAL_MAX_ITEMS);
        }
        return List.copyOf(out);
    }

    private static KnowledgeQaScope defaults() {
        return new KnowledgeQaScope(KNOWLEDGE_QA_DEFAULT_AUTO_MANAGED, KNOWLEDGE_QA_DEFAULT_CORPORA);
    }

    private record Stored(KnowledgeQaScope scope, boolean defaulted) {
    }

    /**
     * GET 响应视图：配置本体、是否缺省、生效语料列表。
     */
    public record KnowledgeQaScopeView(
            KnowledgeQaScope scope, boolean defaulted, List<String> effectiveCorpora) {
    }
}
