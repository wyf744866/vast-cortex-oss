package cn.com.vastbase.vastcortex.service;

import cn.com.vastbase.vastcortex.api.dto.ProjectMatrixResponse;

import java.util.List;
import java.util.Optional;

/**
 * 项目 × 资源矩阵聚合：一次读回全部项目及其模型覆盖、知识 / MCP 标注与评测绑定。
 * 只读，不触发探活；知识 / MCP / 评测列仅含启用项（与 runtime 可用清单对齐）。
 */
public interface ProjectResourceMatrixService {

    List<ProjectMatrixResponse> rows();

    Optional<ProjectMatrixResponse> rowOf(String project);
}
