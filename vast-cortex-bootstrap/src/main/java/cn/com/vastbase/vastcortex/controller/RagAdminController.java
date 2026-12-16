package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.ChunkPresetResponse;
import cn.com.vastbase.vastcortex.api.dto.RagIndexStatusResponse;
import cn.com.vastbase.vastcortex.api.dto.RagSearchRequest;
import cn.com.vastbase.vastcortex.api.dto.RagSearchResponse;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPresetEntry;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.rag.admin.service.RagIndexAdminService;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 管理面（D10/D11）。旧 {@code POST /rebuild} 已删除，重建走 {@code POST .../corpora/{key}/rebuild}。
 */
@Tag(name = "RAG 索引管理", description = "RAG 顶层聚合状态；语料库 CRUD / rebuild / 试搜见 corpora 子路径。"
        + "需用户 JWT 鉴权（缺失或无效返回 401）。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/rag")
public class RagAdminController {

    private final RagIndexAdminService ragIndexAdminService;
    private final RagCorpusAdminService ragCorpusAdminService;

    public RagAdminController(RagIndexAdminService ragIndexAdminService,
                              RagCorpusAdminService ragCorpusAdminService) {
        this.ragIndexAdminService = ragIndexAdminService;
        this.ragCorpusAdminService = ragCorpusAdminService;
    }

    @Operation(summary = "查询 RAG 顶层聚合状态",
            description = "D10：仅返回顶层 status。enabled 且有内容的语料库参与聚合；无贡献库时为 READY。"
                    + "语料详情（含 exactIndexError）见 GET /api/v1/admin/rag/corpora。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public RagIndexStatusResponse status() {
        return RagIndexStatusResponse.from(ragIndexAdminService.status());
    }

    @Operation(summary = "Admin 试搜",
            description = "不经 convert，直接对指定语料库试搜。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "试搜成功"),
            @ApiResponse(responseCode = "400", description = "参数无效"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @PostMapping("/search")
    public RagSearchResponse search(@Valid @RequestBody RagSearchRequest request) {
        Map<String, String> filters = request.getFilters();
        if (filters == null) {
            filters = new HashMap<>();
        }
        return RagSearchResponse.from(ragCorpusAdminService.search(
                CorpusKey.of(request.getCorpus()),
                request.getQuery(),
                filters,
                request.getTopK()));
    }

    @Operation(summary = "列出 GENERIC 解析器支持的扩展名")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/parsers")
    public Map<String, List<String>> parsers() {
        return Map.of("extensions", ragCorpusAdminService.listParserExtensions());
    }

    @Operation(summary = "列出 MANAGED 分块预设",
            description = "六套 id、展示名与说明。semantic 是否可选由控制台结合系统 Embedding 决定。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/chunk-presets")
    public List<ChunkPresetResponse> chunkPresets() {
        List<ChunkPresetEntry> entries = ragCorpusAdminService.listChunkPresets();
        List<ChunkPresetResponse> out = new ArrayList<>();
        if (entries != null) {
            for (ChunkPresetEntry entry : entries) {
                out.add(ChunkPresetResponse.from(entry));
            }
        }
        return out;
    }
}
