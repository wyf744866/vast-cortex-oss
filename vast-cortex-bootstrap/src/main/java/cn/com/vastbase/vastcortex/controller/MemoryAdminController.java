package cn.com.vastbase.vastcortex.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;

/**
 * Memory 管理面占位：T1 返回空列表，不实现提炼与晋升。
 */
@Tag(name = "Memory 管理", description = "T1 占位接口，返回空列表。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@ConditionalOnProperty(name = "vast-cortex.agent.http-enabled", havingValue = "true")
@RestController
@RequestMapping("/api/v1/admin/memory")
public class MemoryAdminController {

    @Operation(summary = "查询 Memory 条目", description = "T1 不实现提炼与晋升，固定返回空列表。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "空列表"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
    })
    @GetMapping
    public List<Object> list() {
        return Collections.emptyList();
    }
}
