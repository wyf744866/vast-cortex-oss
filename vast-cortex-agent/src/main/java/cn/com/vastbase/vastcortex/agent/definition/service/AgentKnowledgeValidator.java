package cn.com.vastbase.vastcortex.agent.definition.service;

import cn.com.vastbase.vastcortex.agent.definition.AgentDefinitionConstants;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentDefinitionConfig;
import cn.com.vastbase.vastcortex.agent.definition.model.AgentKnowledges;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteDatasetRef;
import cn.com.vastbase.vastcortex.agent.definition.model.RemoteKnowledgeBinding;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.remote.RemoteKnowledgeDefaults;
import cn.com.vastbase.vastcortex.rag.remote.adapter.RemoteKnowledgeAdapterRegistry;
import cn.com.vastbase.vastcortex.rag.remote.exception.RemoteKnowledgeUnavailableException;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDataset;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteKnowledgeService;
import cn.com.vastbase.vastcortex.rag.remote.service.RemoteRetrievalConfigSupport;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * 写入时校验 {@code knowledges} 引用：语料存在且 enabled；远程连接可达且数据集 id 在实时列表中。
 * 读库与快照反序列化只做形状校验，不经过本类。
 */
@Component
public class AgentKnowledgeValidator {

    private final CorpusRegistry corpusRegistry;
    private final RemoteKnowledgeService remoteKnowledgeService;
    private final RemoteKnowledgeAdapterRegistry adapterRegistry;
    private final RemoteRetrievalConfigSupport retrievalConfigSupport;

    public AgentKnowledgeValidator(
            CorpusRegistry corpusRegistry,
            RemoteKnowledgeService remoteKnowledgeService,
            RemoteKnowledgeAdapterRegistry adapterRegistry,
            RemoteRetrievalConfigSupport retrievalConfigSupport) {
        this.corpusRegistry = corpusRegistry;
        this.remoteKnowledgeService = remoteKnowledgeService;
        this.adapterRegistry = adapterRegistry;
        this.retrievalConfigSupport = retrievalConfigSupport;
    }

    public void validate(AgentDefinitionConfig config) {
        if (config == null) {
            return;
        }
        validate(config.knowledges());
    }

    public void validate(AgentKnowledges knowledges) {
        if (knowledges == null || knowledges.isEmpty()) {
            return;
        }
        for (String key : knowledges.local()) {
            requireEnabledCorpus(key);
        }
        for (RemoteKnowledgeBinding binding : knowledges.remote()) {
            validateRemoteBinding(binding);
        }
    }

    private void requireEnabledCorpus(String key) {
        CorpusKey corpusKey;
        try {
            corpusKey = CorpusKey.of(key);
        } catch (VastCortexBadRequestException e) {
            throw new VastCortexBadRequestException("unknown or invalid corpus: " + key);
        }
        Optional<CorpusDefinition> found = corpusRegistry.find(corpusKey);
        if (found.isEmpty()) {
            throw new VastCortexBadRequestException("unknown corpus: " + key);
        }
        if (!found.get().enabled()) {
            throw new VastCortexBadRequestException("corpus is disabled: " + key);
        }
    }

    private void validateRemoteBinding(RemoteKnowledgeBinding binding) {
        RemoteKnowledgeConnection connection;
        try {
            connection = remoteKnowledgeService.get(binding.connectionId());
        } catch (VastCortexException e) {
            throw new VastCortexBadRequestException(
                    "remote knowledge connection not found: " + binding.connectionId());
        }
        String connectionLabel = connectionLabel(connection);
        if (!connection.isEnabled()) {
            throw new VastCortexBadRequestException(
                    "remote knowledge connection is disabled: " + connectionLabel);
        }
        try {
            adapterRegistry.requireSupported(connection.getType());
        } catch (RuntimeException e) {
            throw new VastCortexBadRequestException(
                    "unsupported remote knowledge type for " + connectionLabel + ": " + connection.getType());
        }
        if (binding.retrievalConfig() != null) {
            retrievalConfigSupport.normalizeOrNull(connection.getType(), binding.retrievalConfig());
        }
        Set<String> liveIds = collectAllDatasetIds(connection);
        for (RemoteDatasetRef dataset : binding.datasets()) {
            if (!liveIds.contains(dataset.id())) {
                throw new VastCortexBadRequestException(
                        "remote dataset not found on " + connectionLabel + ": "
                                + dataset.name() + " (" + dataset.id() + ")");
            }
        }
    }

    private Set<String> collectAllDatasetIds(RemoteKnowledgeConnection connection) {
        String connectionLabel = connectionLabel(connection);
        Set<String> ids = new HashSet<>();
        int page = 1;
        int total;
        while (true) {
            if (page > AgentDefinitionConstants.KNOWLEDGE_VALIDATE_MAX_PAGES) {
                throw new VastCortexBadRequestException(
                        "too many datasets on " + connectionLabel
                                + "; please contact administrator");
            }
            RemoteDatasetQuery query = new RemoteDatasetQuery();
            query.setPage(page);
            query.setPageSize(RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_MAX);
            RemoteDatasetPage result;
            try {
                result = remoteKnowledgeService.listDatasets(connection.getId(), query);
            } catch (VastCortexException e) {
                throw new VastCortexBadRequestException(
                        "remote knowledge unreachable: " + connectionLabel + " (" + e.getMessage() + ")");
            }
            if (result.getItems() != null) {
                for (RemoteDataset item : result.getItems()) {
                    if (item != null && item.getId() != null && !item.getId().isBlank()) {
                        ids.add(item.getId().trim());
                    }
                }
            }
            total = result.getTotal();
            int fetched = page * RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_MAX;
            if (result.getItems() == null
                    || result.getItems().isEmpty()
                    || (total >= 0 && fetched >= total)
                    || result.getItems().size() < RemoteKnowledgeDefaults.DATASET_PAGE_SIZE_MAX) {
                break;
            }
            page += 1;
        }
        return ids;
    }

    private static String connectionLabel(RemoteKnowledgeConnection connection) {
        if (connection.getName() != null && !connection.getName().isBlank()) {
            return connection.getName();
        }
        return connection.getId();
    }
}
