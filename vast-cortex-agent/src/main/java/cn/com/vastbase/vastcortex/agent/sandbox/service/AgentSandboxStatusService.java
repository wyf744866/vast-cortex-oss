package cn.com.vastbase.vastcortex.agent.sandbox.service;

import cn.com.vastbase.vastcortex.agent.sandbox.dto.AgentSandboxStatus;

/**
 * 只读沙盒状态查询。探测 daemon 与本地镜像，不 pull、不创建容器、不改配置。
 */
public interface AgentSandboxStatusService {

    /**
     * 读取当前站点沙盒开关、daemon 连通性与白名单镜像就绪态。
     *
     * @return 状态快照；Docker 不可达时仍返回对象，由字段表达失败
     */
    AgentSandboxStatus current();
}
