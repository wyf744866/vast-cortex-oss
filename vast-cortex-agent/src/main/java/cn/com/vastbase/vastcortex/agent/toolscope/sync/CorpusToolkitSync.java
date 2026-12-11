package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusSearchTool;
import cn.com.vastbase.vastcortex.agent.tool.corpus.CorpusToolConstants;
import cn.com.vastbase.vastcortex.rag.api.KnowledgeRetrieve;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusDefinition;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import cn.com.vastbase.vastcortex.rag.corpus.service.BundledCorpusProvider;
import io.agentscope.core.tool.ToolGroupScope;
import io.agentscope.core.tool.Toolkit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 语料检索工具（{@code search_*}）与 Toolkit 的同步：启动全量 + 运行期热注册/卸载。
 * <p>
 * 只改语料工具组，不装配 Skill 绑定组。
 */
@Component
public class CorpusToolkitSync {

    private static final Logger log = LoggerFactory.getLogger(CorpusToolkitSync.class);

    private final BundledCorpusProvider bundledCorpusProvider;
    private final CorpusRegistry corpusRegistry;
    private final KnowledgeRetrieve knowledgeRetrieve;

    public CorpusToolkitSync(
            BundledCorpusProvider bundledCorpusProvider,
            CorpusRegistry corpusRegistry,
            KnowledgeRetrieve knowledgeRetrieve) {
        this.bundledCorpusProvider = bundledCorpusProvider;
        this.corpusRegistry = corpusRegistry;
        this.knowledgeRetrieve = knowledgeRetrieve;
    }

    /** 启动：装载随包语料工具。 */
    public synchronized void syncAll(Toolkit toolkit) {
        bundledCorpusProvider.ensureBundledCorporaLoaded();
        Map<String, CorpusDefinition> enabledByKey = indexEnabledCorpora();
        registerAllCorpusTools(toolkit, enabledByKey);
    }

    public synchronized void registerCorpus(Toolkit toolkit, CorpusDefinition definition) {
        if (!definition.enabled()) {
            return;
        }
        registerCorpusTools(toolkit, definition);
    }

    public synchronized void unregisterCorpus(Toolkit toolkit, CorpusKey key) {
        String groupName = CorpusToolConstants.corpusGroupName(key.value());
        toolkit.removeToolGroups(List.of(groupName));
        log.info("Unregistered corpus tools for {}", key);
    }

    private void registerAllCorpusTools(Toolkit toolkit, Map<String, CorpusDefinition> enabledByKey) {
        for (CorpusDefinition definition : enabledByKey.values()) {
            registerCorpusTools(toolkit, definition);
        }
    }

    private void registerCorpusTools(Toolkit toolkit, CorpusDefinition definition) {
        String groupName = CorpusToolConstants.corpusGroupName(definition.key().value());
        if (toolkit.getToolGroup(groupName) == null) {
            toolkit.createToolGroup(
                    groupName,
                    "Knowledge corpus " + definition.key().value(),
                    false,
                    ToolGroupScope.EXTERNAL);
        }
        for (String toolName : toolNamesFor(definition.key())) {
            if (toolkit.getTool(toolName) != null) {
                continue;
            }
            CorpusSearchTool tool = new CorpusSearchTool(
                    toolName, definition.key(), corpusRegistry, knowledgeRetrieve);
            toolkit.registration().agentTool(tool).group(groupName).apply();
        }
    }

    private Map<String, CorpusDefinition> indexEnabledCorpora() {
        Map<String, CorpusDefinition> out = new LinkedHashMap<>();
        for (CorpusDefinition definition : corpusRegistry.listEnabled()) {
            out.put(definition.key().value(), definition);
        }
        return out;
    }

    public static Set<String> toolNamesFor(CorpusKey key) {
        Set<String> names = new LinkedHashSet<>();
        names.add(CorpusToolConstants.toolNameForCorpus(key.value()));
        return names;
    }
}
