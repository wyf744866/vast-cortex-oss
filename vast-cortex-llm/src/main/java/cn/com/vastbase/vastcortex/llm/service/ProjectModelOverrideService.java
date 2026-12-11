package cn.com.vastbase.vastcortex.llm.service;

import java.util.List;

/**
 * 模型按项目覆盖的读写与视图。
 *
 * <p>五个键：default / vision 指向场景别名（继承整条 fallback 链），
 * embedding / rerank / ocr 指向目录模型。写入在服务端校验目标可用性；
 * 覆盖失效（目标被删/禁用）不回退全局——矩阵以 {@code usable=false} 显式暴露。
 */
public interface ProjectModelOverrideService {

    /** 全部项目的覆盖视图（矩阵用）。仅含有覆盖行的项目。 */
    List<ProjectModelOverrides> listAll();

    /** 单项目覆盖视图（Key 详情用）。项目不存在覆盖时各键为 null。 */
    ProjectModelOverrides listByProject(String project);

    /**
     * 覆盖写入：五个键各自独立，null 表示清除（回到系统默认）。
     * inference 键实际发生变化时递增配置 revision；chat 键变更不递增（不改拉取包内容）。
     */
    ProjectModelOverrides save(String project, ProjectModelOverrideWrite write);

    /** 单键覆盖视图；null 表示未覆盖。value 为场景别名或目录模型 id。 */
    final class OverrideCell {

        private final String value;
        private final String label;
        private final boolean usable;

        public OverrideCell(String value, String label, boolean usable) {
            this.value = value;
            this.label = label;
            this.usable = usable;
        }

        public String getValue() {
            return value;
        }

        /** 展示名：场景别名原样，目录模型取名称；失效时可能为空。 */
        public String getLabel() {
            return label;
        }

        public boolean isUsable() {
            return usable;
        }
    }

    /** 一个项目五个键的覆盖快照。 */
    final class ProjectModelOverrides {

        private final String project;
        private final OverrideCell defaultTarget;
        private final OverrideCell visionTarget;
        private final OverrideCell embeddingModel;
        private final OverrideCell rerankModel;
        private final OverrideCell ocrModel;

        public ProjectModelOverrides(String project,
                                     OverrideCell defaultTarget,
                                     OverrideCell visionTarget,
                                     OverrideCell embeddingModel,
                                     OverrideCell rerankModel,
                                     OverrideCell ocrModel) {
            this.project = project;
            this.defaultTarget = defaultTarget;
            this.visionTarget = visionTarget;
            this.embeddingModel = embeddingModel;
            this.rerankModel = rerankModel;
            this.ocrModel = ocrModel;
        }

        public String getProject() {
            return project;
        }

        public OverrideCell getDefaultTarget() {
            return defaultTarget;
        }

        public OverrideCell getVisionTarget() {
            return visionTarget;
        }

        public OverrideCell getEmbeddingModel() {
            return embeddingModel;
        }

        public OverrideCell getRerankModel() {
            return rerankModel;
        }

        public OverrideCell getOcrModel() {
            return ocrModel;
        }
    }

    /** 覆盖写入请求；null / 空白即清除该键。 */
    final class ProjectModelOverrideWrite {

        private final String defaultTarget;
        private final String visionTarget;
        private final String embeddingModel;
        private final String rerankModel;
        private final String ocrModel;

        public ProjectModelOverrideWrite(String defaultTarget,
                                         String visionTarget,
                                         String embeddingModel,
                                         String rerankModel,
                                         String ocrModel) {
            this.defaultTarget = defaultTarget;
            this.visionTarget = visionTarget;
            this.embeddingModel = embeddingModel;
            this.rerankModel = rerankModel;
            this.ocrModel = ocrModel;
        }

        public String getDefaultTarget() {
            return defaultTarget;
        }

        public String getVisionTarget() {
            return visionTarget;
        }

        public String getEmbeddingModel() {
            return embeddingModel;
        }

        public String getRerankModel() {
            return rerankModel;
        }

        public String getOcrModel() {
            return ocrModel;
        }
    }
}
