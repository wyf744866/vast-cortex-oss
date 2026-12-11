package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.config.AgentProperties;
import cn.com.vastbase.vastcortex.agent.skill.admin.SkillAdminService;
import cn.com.vastbase.vastcortex.agent.skill.catalog.OverlaySkillCatalog;
import cn.com.vastbase.vastcortex.agent.skill.install.SkillInstallService;
import cn.com.vastbase.vastcortex.api.dto.SkillBoundToolResponse;
import cn.com.vastbase.vastcortex.api.dto.SkillComposePrepareRequest;
import cn.com.vastbase.vastcortex.api.dto.SkillDetailResponse;
import cn.com.vastbase.vastcortex.api.dto.SkillEnabledRequest;
import cn.com.vastbase.vastcortex.api.dto.SkillInstallConfirmRequest;
import cn.com.vastbase.vastcortex.api.dto.SkillInstallPrepareResponse;
import cn.com.vastbase.vastcortex.api.dto.SkillViewResponse;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Skill 管理面：列表、启停、删除、上传/手录安装（prepare → confirm）。
 * 随包内置只读，禁止同名覆盖与删除。
 */
@Tag(name = "Skill 管理", description = "列出生效技能、启停 runtime、安装自定义 Skill。"
        + "需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/skills")
public class SkillAdminController {

    private final SkillAdminService skillAdminService;
    private final SkillInstallService skillInstallService;
    private final AgentProperties properties;

    public SkillAdminController(
            SkillAdminService skillAdminService,
            SkillInstallService skillInstallService,
            AgentProperties properties) {
        this.skillAdminService = skillAdminService;
        this.skillInstallService = skillInstallService;
        this.properties = properties;
    }

    @Operation(summary = "查询生效技能列表",
            description = "覆盖合成后的列表：运行期仓库覆盖同名随包内置。"
                    + "空仓库返回空列表。",
            parameters = {
                    @Parameter(name = "X-Tenant-Id", in = ParameterIn.HEADER, required = false,
                            description = "已忽略：JWT 面固定使用站点缺省 tenant")
            })
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<SkillViewResponse> list() {
        String tenantId = properties.getDefaultTenantId();
        List<OverlaySkillCatalog.SkillView> views = skillAdminService.list(tenantId);
        List<SkillViewResponse> out = new ArrayList<>();
        for (OverlaySkillCatalog.SkillView view : views) {
            out.add(SkillViewResponse.from(view));
        }
        return out;
    }

    @Operation(summary = "启停运行期技能",
            description = "只写运行期仓库。直接修改随包内置返回 409。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新成功"),
            @ApiResponse(responseCode = "400", description = "技能名为空"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "运行期仓库中不存在该技能"),
            @ApiResponse(responseCode = "409", description = "拒绝原地修改随包内置"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @PutMapping("/{name}/enabled")
    public SkillViewResponse setEnabled(
            @PathVariable String name,
            @Valid @RequestBody SkillEnabledRequest request) {
        String tenantId = properties.getDefaultTenantId();
        return SkillViewResponse.from(skillAdminService.setEnabled(name, tenantId, request.isEnabled()));
    }

    @Operation(summary = "删除运行期技能",
            description = "只删 runtime 仓库行。bundled 不可删；仅 bundled 存在时返回 409。")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "删除成功"),
            @ApiResponse(responseCode = "400", description = "技能名为空"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
            @ApiResponse(responseCode = "404", description = "运行期仓库中不存在该技能"),
            @ApiResponse(responseCode = "409", description = "拒绝删除随包内置"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @DeleteMapping("/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String name) {
        skillAdminService.delete(name);
    }

    @Operation(summary = "列出可绑定业务工具",
            description = "供手录组装 requiredTools 下拉；来自 SkillBoundToolRegistry，非 Agent 内置 toolkit。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/bound-tools")
    public List<SkillBoundToolResponse> listBoundTools() {
        List<SkillBoundToolResponse> out = new ArrayList<>();
        for (SkillAdminService.BoundToolView view : skillAdminService.listBoundTools()) {
            out.add(SkillBoundToolResponse.from(view));
        }
        return out;
    }

    @Operation(summary = "查询生效技能详情",
            description = "覆盖合成后的详情：含完整 SKILL.md 与附属资源。USER 只读可看。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "400", description = "技能名为空"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "技能不存在"),
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{name}")
    public SkillDetailResponse getDetail(@PathVariable String name) {
        String tenantId = properties.getDefaultTenantId();
        return SkillDetailResponse.from(skillAdminService.getDetail(name, tenantId));
    }

    @Operation(summary = "上传准备安装草稿",
            description = "表单字段名 MUST 为 file；支持 .zip 或 .md（推荐 SKILL.md）。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "草稿已创建"),
            @ApiResponse(responseCode = "400", description = "包不合法"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
            @ApiResponse(responseCode = "409", description = "与 bundled 同名"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping(value = "/import/prepare", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SkillInstallPrepareResponse prepareImport(
            HttpServletRequest request,
            @Parameter(description = "Skill 包", required = true)
            @RequestParam("file") MultipartFile file) throws IOException {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        if (file == null || file.isEmpty()) {
            throw new VastCortexBadRequestException("file is required");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            filename = "upload.bin";
        }
        return SkillInstallPrepareResponse.from(
                skillInstallService.prepareUpload(actor.getId(), filename, file.getBytes()));
    }

    @Operation(summary = "手录组装准备安装草稿",
            description = "按本仓规格组装 SKILL.md 后进入与上传相同的草稿流。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "草稿已创建"),
            @ApiResponse(responseCode = "400", description = "字段不合法"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
            @ApiResponse(responseCode = "409", description = "与 bundled 同名"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/compose/prepare")
    public SkillInstallPrepareResponse prepareCompose(
            HttpServletRequest request,
            @Valid @RequestBody SkillComposePrepareRequest body) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        return SkillInstallPrepareResponse.from(skillInstallService.prepareCompose(
                actor.getId(),
                new SkillInstallService.ComposeSpec(
                        body.getName(),
                        body.getDescription(),
                        body.getBody(),
                        body.getSchemaVersion(),
                        body.getMaxCapability(),
                        body.getRequiredTools(),
                        body.getKnowledgeCorpora(),
                        body.getEnabled())));
    }

    @Operation(summary = "确认安装草稿",
            description = "写入 runtime 仓库；bundled 同名拒绝；runtime 同名需 overwrite=true。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "安装成功"),
            @ApiResponse(responseCode = "400", description = "草稿无效"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
            @ApiResponse(responseCode = "404", description = "草稿不存在或非本人"),
            @ApiResponse(responseCode = "409", description = "bundled 冲突或 runtime 同名未覆盖"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/install-drafts/{draftId}/confirm")
    public SkillViewResponse confirmInstall(
            HttpServletRequest request,
            @PathVariable String draftId,
            @RequestBody(required = false) SkillInstallConfirmRequest body) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        boolean overwrite = body != null && body.isOverwrite();
        String maxCapability = body == null ? null : body.getMaxCapability();
        return SkillViewResponse.from(skillInstallService.confirm(
                actor.getId(), draftId, overwrite, properties.getDefaultTenantId(), maxCapability));
    }

    @Operation(summary = "丢弃安装草稿")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "已丢弃"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效"),
            @ApiResponse(responseCode = "403", description = "角色不足"),
            @ApiResponse(responseCode = "404", description = "草稿不存在或非本人"),
    })
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    @DeleteMapping("/install-drafts/{draftId}")
    public void discardInstall(HttpServletRequest request, @PathVariable String draftId) {
        CurrentUser actor = AgentAuthAttributes.requireCurrentUser(request);
        skillInstallService.discard(actor.getId(), draftId);
    }
}
