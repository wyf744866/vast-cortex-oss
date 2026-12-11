package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScope;
import cn.com.vastbase.vastcortex.agent.skill.KnowledgeQaScopeService;
import cn.com.vastbase.vastcortex.api.dto.KnowledgeQaScopeResponse;
import cn.com.vastbase.vastcortex.api.dto.KnowledgeQaScopeUpdateRequest;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 测一测 knowledge-qa 检索范围管理。
 */
@Tag(name = "知识检索范围", description = "测一测 knowledge-qa 生效语料范围；写权限 admin+。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/knowledge-qa")
public class KnowledgeQaScopeAdminController {

    private final KnowledgeQaScopeService knowledgeQaScopeService;

    public KnowledgeQaScopeAdminController(KnowledgeQaScopeService knowledgeQaScopeService) {
        this.knowledgeQaScopeService = knowledgeQaScopeService;
    }

    @Operation(summary = "读取 knowledge-qa 检索范围（未保存过返回缺省）")
    @GetMapping("/scope")
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    public KnowledgeQaScopeResponse get() {
        return KnowledgeQaScopeResponse.from(knowledgeQaScopeService.get());
    }

    @Operation(summary = "保存 knowledge-qa 检索范围")
    @PutMapping("/scope")
    @RequireRoles({UserRole.ADMIN, UserRole.SUPERADMIN})
    public KnowledgeQaScopeResponse save(@Valid @RequestBody KnowledgeQaScopeUpdateRequest body) {
        KnowledgeQaScope scope = new KnowledgeQaScope(
                body.isAutoManaged(),
                body.getCorpora());
        return KnowledgeQaScopeResponse.from(knowledgeQaScopeService.save(scope));
    }
}
