package cn.com.vastbase.vastcortex.agent.skill;

import java.util.List;

/**
 * 测一测 knowledge-qa 检索范围配置（{@code vc_runtime_setting} scope {@code knowledge.qa}）。
 */
public final class KnowledgeQaScope {

    private boolean autoManaged;
    private List<String> corpora;

    public KnowledgeQaScope() {
        this.autoManaged = true;
        this.corpora = List.of();
    }

    public KnowledgeQaScope(boolean autoManaged, List<String> corpora) {
        this.autoManaged = autoManaged;
        this.corpora = corpora == null ? List.of() : List.copyOf(corpora);
    }

    public boolean isAutoManaged() {
        return autoManaged;
    }

    public void setAutoManaged(boolean autoManaged) {
        this.autoManaged = autoManaged;
    }

    public List<String> getCorpora() {
        return corpora;
    }

    public void setCorpora(List<String> corpora) {
        this.corpora = corpora == null ? List.of() : List.copyOf(corpora);
    }
}
