package cn.com.vastbase.vastcortex.common.probe;

/**
 * 全量探活 sweep 入口。定时调度与各资源探针通过此契约解耦。
 */
public interface EnabledConnectionProbeSweep {

    void probeEnabledAllAsync();
}
