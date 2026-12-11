package cn.com.vastbase.vastcortex.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.ArrayList;
import java.util.List;

@Schema(description = "更新测一测 knowledge-qa 检索范围")
public class KnowledgeQaScopeUpdateRequest {

    @Schema(description = "是否自动并入全部 enabled MANAGED 语料")
    private boolean autoManaged = true;

    @Schema(description = "显式勾选的语料 key")
    private List<String> corpora = new ArrayList<>();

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
}
