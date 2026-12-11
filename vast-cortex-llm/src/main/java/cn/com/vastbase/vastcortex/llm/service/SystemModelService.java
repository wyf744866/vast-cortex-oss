package cn.com.vastbase.vastcortex.llm.service;

import cn.com.vastbase.vastcortex.llm.model.ModelConfig;
import cn.com.vastbase.vastcortex.llm.entity.SystemModel;
import cn.com.vastbase.vastcortex.llm.model.SystemModelSpec;

import java.util.List;
import java.util.Optional;

/**
 * 系统模型指定。调用方只认别名，网关和 SQL 改写都从这里解析。
 */
public interface SystemModelService {

    /**
     * 控制台视图：全部保留别名（未配置的也占位）加上实施自建的对话别名。
     */
    List<SystemModel> list();

    /**
     * 取别名当前指定的模型。模型被停用或删除时视为未指定。
     */
    Optional<ModelConfig> assigned(String alias);

    /**
     * 已指定可用模型的对话别名。{@code GET /v1/models} 与拉取包 {@code models} 用它。
     */
    List<String> aliases();

    /**
     * 网关转发链：主模型加备选，按能力过滤。别名未登记或不是对话别名时报错。
     */
    List<ModelConfig> gatewayChain(String alias);

    /**
     * 网关转发链（按调用方项目）：{@code default} / {@code vision} 存在覆盖时解析目标场景的
     * 整条链（含 fallback）；其余别名与无覆盖时等同 {@link #gatewayChain(String)}。
     * 覆盖目标失效直接体现为链空或报错，不回退全局。
     */
    List<ModelConfig> gatewayChain(String alias, String project);

    /**
     * 目录模型可用性（存在、enabled、已挂连接）。项目覆盖写入校验与矩阵视图共用。
     */
    Optional<ModelConfig> usableCatalogModel(String modelId);

    /**
     * inference 固定键（embedding / rerank / ocr）按项目解析：覆盖可用取覆盖模型；
     * 无覆盖取系统默认；覆盖失效返回空（不回退默认）。进程内调用请用 {@link #assigned(String)}。
     */
    Optional<ModelConfig> assignedForProject(String inferenceAlias, String project);

    void assign(SystemModelSpec spec);

    /**
     * 新建自定义对话别名。别名已存在（含保留名）时冲突失败，避免「新增」误清空已有指定。
     */
    void create(SystemModelSpec spec);

    /**
     * 删除别名定义。保留别名删掉后回到未指定状态，控制台仍会占位展示。
     */
    void remove(String alias);

    /**
     * 目录模型删除时摘掉引用它的别名，避免拉取继续交出已删除连接。别名定义本身保留。
     */
    void releaseModel(String modelId);
}
