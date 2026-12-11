package cn.com.vastbase.vastcortex.api.dto;

import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "测一测 knowledge-qa 检索范围")
public class KnowledgeQaScopeResponse {

    @Schema(description = "是否自动并入全部 enabled MANAGED 语料")
    private boolean autoManaged;

    @Schema(description = "显式勾选的语料 key")
    private List<String> corpora = new ArrayList<>();

    @Schema(description = "当前为缺省值（尚未落库）")
    private boolean defaulted;

    @Schema(description = "计算后的生效语料 key 列表")
    private List<String> effectiveCorpora = new ArrayList<>();

    public static KnowledgeQaScopeResponse from(KnowledgeQaScopeService.KnowledgeQaScopeView view) {
        KnowledgeQaScopeResponse response = new KnowledgeQaScopeResponse();
        response.autoManaged = view.scope().isAutoManaged();
        response.corpora = new ArrayList<>(view.scope().getCorpora());
        response.defaulted = view.defaulted();
        response.effectiveCorpora = new ArrayList<>(view.effectiveCorpora());
        return response;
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
        this.corpora = corpora == null ? new ArrayList<>() : new ArrayList<>(corpora);
    }

    public boolean isDefaulted() {
        return defaulted;
    }

    public void setDefaulted(boolean defaulted) {
        this.defaulted = defaulted;
    }

    public List<String> getEffectiveCorpora() {
        return effectiveCorpora;
    }

    public void setEffectiveCorpora(List<String> effectiveCorpora) {
        this.effectiveCorpora = effectiveCorpora == null
                ? new ArrayList<>()
                : new ArrayList<>(effectiveCorpora);
    }
}
