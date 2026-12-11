package cn.com.vastbase.vastcortex.mcp.mapper;

import cn.com.vastbase.vastcortex.common.probe.model.ProbeWriteDecision;
import cn.com.vastbase.vastcortex.mcp.entity.RemoteMcpEndpointRecord;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.time.Instant;

/**
 * vc_remote_mcp 表行访问。领域转换在 {@link RemoteMcpEndpointRecord}；探活 CAS 走 XML（设计 D5）。
 */
public interface RemoteMcpEndpointMapper extends BaseMapper<RemoteMcpEndpointRecord> {

    /**
     * CAS 写探活列（只动 probe 列，不碰 updated_at / status）。
     * 期望值非空时作为 WHERE 条件：配置变更后 {@code updated_at} 变化使陈旧探活结论写失败。
     *
     * @return 命中行数（0 = 行不存在或条件不匹配）
     */
    int updateProbeCas(@Param("id") String id,
                       @Param("expectedFailures") Integer expectedFailures,
                       @Param("expectedUpdatedAt") Instant expectedUpdatedAt,
                       @Param("d") ProbeWriteDecision decision);
}
