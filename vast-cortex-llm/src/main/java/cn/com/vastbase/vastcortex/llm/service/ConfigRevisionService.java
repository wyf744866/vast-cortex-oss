package cn.com.vastbase.vastcortex.llm.service;

/**
 * 全场配置版本。连接或系统模型变更时递增，供拉取判断是否需要换快照。
 * 实现与仓储在本模块（{@code vc_config_revision}）。
 */
public interface ConfigRevisionService {

    long current();

    void increment();

    /**
     * 探活可用性翻转时递增。实现暂与 {@link #increment()} 相同，便于审计按来源区分。
     */
    void incrementFromProbe();
}
