package cn.com.vastbase.vastcortex.evaluation.service;

import cn.com.vastbase.vastcortex.evaluation.model.EvaluationConnection;

import java.util.List;

/**
 * 评测系统登记。本期只接受 langfuse，不转发 trace。
 * 按 API Key 项目名绑定；未绑定不对任何 runtime 可见。
 */
public interface EvaluationService {

    List<EvaluationConnection> list();

    /** 只读全量列表，不触发探活调度（矩阵等聚合读取用）。 */
    List<EvaluationConnection> listQuiet();

    List<EvaluationConnection> listEnabledForProject(String projectName);

    boolean hasProjectBinding(String projectName);

    EvaluationConnection get(String id);

    EvaluationConnection create(EvaluationConnection connection);

    EvaluationConnection update(EvaluationConnection connection);

    void delete(String id);

    void refreshProbe(String id);
}
