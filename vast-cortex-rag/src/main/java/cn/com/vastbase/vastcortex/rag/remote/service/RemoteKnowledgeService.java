package cn.com.vastbase.vastcortex.rag.remote.service;

import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetPage;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteDatasetQuery;
import cn.com.vastbase.vastcortex.rag.remote.model.RemoteKnowledgeConnection;

import java.util.List;
import java.util.Map;

/**
 * 知识库来源登记。类型须为已注册适配器；业务面不代理检索。
 */
public interface RemoteKnowledgeService {

    List<RemoteKnowledgeConnection> list();

    List<RemoteKnowledgeConnection> listEnabled();

    /** 只读全量列表，不触发探活调度（矩阵等聚合读取用）。 */
    List<RemoteKnowledgeConnection> listQuiet();

    RemoteKnowledgeConnection get(String id);

    RemoteKnowledgeConnection create(RemoteKnowledgeConnection connection);

    /** @param createdBy 平台用户 id；空则回落种子 superadmin id */
    RemoteKnowledgeConnection create(RemoteKnowledgeConnection connection, String createdBy);

    RemoteKnowledgeConnection update(RemoteKnowledgeConnection connection);

    void delete(String id);

    /** 显式刷新单条探活（异步入队）。 */
    void refreshProbe(String id);

    /** 实时列数据集（不走探活摘要缓存）；连接须 enabled。 */
    RemoteDatasetPage listDatasets(String id, RemoteDatasetQuery query);

    /** 单条知识的项目标注：空 = 全项目下发，非空 = 仅标注项目。 */
    List<String> listProjects(String id);

    /** 全量标注：knowledgeId → 项目名列表（矩阵聚合用）。 */
    Map<String, List<String>> listProjectAnnotations();

    /** 覆盖式保存项目标注；变更会影响下发切片，递增配置 revision。 */
    void saveProjects(String id, List<String> projects);
}
