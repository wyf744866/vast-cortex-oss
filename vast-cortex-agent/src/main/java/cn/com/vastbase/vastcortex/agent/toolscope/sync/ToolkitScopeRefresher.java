package cn.com.vastbase.vastcortex.agent.toolscope.sync;

import cn.com.vastbase.vastcortex.agent.config.ToolsJsonSupport;
import cn.com.vastbase.vastcortex.rag.corpus.registry.CorpusRegistry;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.harness.agent.tools.ToolFilter;
import io.agentscope.harness.agent.tools.ToolsConfig;
import org.springframework.stereotype.Component;

/**
 * 语料库工具面变更后，按当前 registry 重建 allow 并重新套用 {@link ToolFilter}。
 */
@Component
public class ToolkitScopeRefresher {

    private final ToolsJsonSupport toolsJsonSupport;
    private final CorpusRegistry corpusRegistry;

    public ToolkitScopeRefresher(ToolsJsonSupport toolsJsonSupport, CorpusRegistry corpusRegistry) {
        this.toolsJsonSupport = toolsJsonSupport;
        this.corpusRegistry = corpusRegistry;
    }

    public void refresh(Toolkit toolkit) {
        if (toolkit == null) {
            return;
        }
        ToolsConfig base = toolsJsonSupport.loadAndValidate();
        ToolsConfig merged = toolsJsonSupport.mergeCorpusSearchTools(base, corpusRegistry);
        ToolFilter.apply(toolkit, merged);
    }
}
