package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.api.dto.RagCorpusCreateRequest;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusDetailResponse;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusDocumentActionResponse;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusDocumentIdsRequest;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusDocumentPageResponse;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusImportResponse;
import cn.com.vastbase.vastcortex.api.dto.RagCorpusPatchRequest;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentActionResult;
import cn.com.vastbase.vastcortex.rag.admin.model.CorpusDocumentPage;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicy;
import cn.com.vastbase.vastcortex.rag.corpus.model.ChunkPolicyType;
import cn.com.vastbase.vastcortex.rag.corpus.model.CorpusKey;
import cn.com.vastbase.vastcortex.rag.admin.model.RagCorpusDetailView;
import cn.com.vastbase.vastcortex.rag.admin.service.RagCorpusAdminService;
import cn.com.vastbase.vastcortex.auth.model.CurrentUser;
import cn.com.vastbase.vastcortex.auth.model.UserRole;
import cn.com.vastbase.vastcortex.interceptor.AgentAuthAttributes;
import cn.com.vastbase.vastcortex.interceptor.RequireRoles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Tag(name = "RAG 场景知识库", description = "场景库 CRUD、导入、rebuild。需用户 JWT 鉴权。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/rag/corpora")
public class RagCorpusAdminController {

    private final RagCorpusAdminService ragCorpusAdminService;

    public RagCorpusAdminController(RagCorpusAdminService ragCorpusAdminService) {
        this.ragCorpusAdminService = ragCorpusAdminService;
    }

    @Operation(summary = "列出场景知识库")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping
    public List<RagCorpusDetailResponse> list() {
        List<RagCorpusDetailView> views = ragCorpusAdminService.listCorpora();
        List<RagCorpusDetailResponse> out = new ArrayList<>();
        for (RagCorpusDetailView view : views) {
            out.add(RagCorpusDetailResponse.from(view));
        }
        return out;
    }

    @Operation(summary = "查询单个场景知识库")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "语料库不存在")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{key}")
    public RagCorpusDetailResponse get(
            @PathVariable @Parameter(description = "场景库 key", example = "demo_kb") String key) {
        return RagCorpusDetailResponse.from(ragCorpusAdminService.getCorpus(CorpusKey.of(key)));
    }

    @Operation(summary = "创建 MANAGED 场景知识库")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "创建成功"),
            @ApiResponse(responseCode = "400", description = "参数无效或 key 冲突"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RagCorpusDetailResponse create(@Valid @RequestBody RagCorpusCreateRequest request,
                                          HttpServletRequest httpRequest) {
        CurrentUser currentUser = AgentAuthAttributes.requireCurrentUser(httpRequest);
        ChunkPolicy policy = resolveChunkPolicy(request.getChunkPolicyType(), request.getChunkPolicyParams());
        return RagCorpusDetailResponse.from(ragCorpusAdminService.createManagedCorpus(
                request.getKey(),
                request.getDisplayName(),
                request.getDescription(),
                request.getFilterKeys(),
                policy,
                request.getTopK(),
                currentUser.getId(),
                request.getChunkPresetId()));
    }

    @Operation(summary = "更新场景知识库",
            description = "修改 chunkPolicy 或 filterKeys 会置 indexStale=true，须 rebuild 后索引才更新。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "更新成功"),
            @ApiResponse(responseCode = "400", description = "参数无效"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "语料库不存在")
    })
    @PatchMapping("/{key}")
    public RagCorpusDetailResponse patch(
            @PathVariable @Parameter(description = "场景库 key") String key,
            @RequestBody RagCorpusPatchRequest request) {
        ChunkPolicy policy = null;
        if (request.getChunkPolicyType() != null) {
            policy = resolveChunkPolicy(request.getChunkPolicyType(), request.getChunkPolicyParams());
        }
        return RagCorpusDetailResponse.from(ragCorpusAdminService.patchCorpus(
                CorpusKey.of(key),
                request.getDisplayName(),
                request.getDescription(),
                request.getFilterKeys(),
                policy,
                request.getEnabled(),
                request.getChunkPresetId()));
    }

    @Operation(summary = "删除 MANAGED 场景知识库", description = "BUNDLED 库不可删除。")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "删除成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "语料库不存在"),
            @ApiResponse(responseCode = "409", description = "BUNDLED 库或删除失败")
    })
    @DeleteMapping("/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable @Parameter(description = "场景库 key") String key) {
        ragCorpusAdminService.deleteManagedCorpus(CorpusKey.of(key));
    }

    @Operation(summary = "导入语料（multipart 单文件或 zip）",
            description = "仅落盘，不触发 rebuild。zip 内不支持扩展名按条跳过。表单字段名 MUST 为 file。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "导入完成（含部分 skipped）"),
            @ApiResponse(responseCode = "400", description = "扩展名不支持或语料库不存在"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效")
    })
    @PostMapping("/{key}/import")
    public RagCorpusImportResponse importFiles(
            @PathVariable @Parameter(description = "场景库 key") String key,
            @Parameter(description = "单文件或 zip", required = true) @RequestParam("file") MultipartFile file) throws IOException {
        CorpusKey corpusKey = CorpusKey.of(key);
        String originalName = file.getOriginalFilename();
        if (originalName == null) {
            originalName = "upload.bin";
        }
        String lower = originalName.toLowerCase();
        if (lower.endsWith(".zip")) {
            return RagCorpusImportResponse.from(
                    ragCorpusAdminService.importZip(corpusKey, file.getInputStream()));
        }
        return RagCorpusImportResponse.from(ragCorpusAdminService.importFile(
                corpusKey, originalName, file.getInputStream(), file.getSize()));
    }

    @Operation(summary = "全量重建该场景库向量索引",
            description = "索引需重建时异步受理并返回 202；已是最新时同步返回 400。"
                    + "import 后须显式调用本接口。未激活 Embedding 时返回 503；该库已在构建中返回 409。")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "重建已受理"),
            @ApiResponse(responseCode = "400", description = "索引已是最新，无需重建"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "语料库不存在"),
            @ApiResponse(responseCode = "409", description = "该库 rebuild 已在进行中"),
            @ApiResponse(responseCode = "503", description = "Embedding 未激活或不可用")
    })
    @PostMapping("/{key}/rebuild")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void rebuild(
            @PathVariable @Parameter(description = "场景库 key") String key,
            @Parameter(description = "是否强制重建（忽略指纹未变）") @RequestParam(value = "force", defaultValue = "false") boolean force) {
        ragCorpusAdminService.requestRebuild(CorpusKey.of(key), force);
    }

    @Operation(summary = "分页列出 MANAGED 语料文件")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "查询成功"),
            @ApiResponse(responseCode = "401", description = "JWT 缺失或无效"),
            @ApiResponse(responseCode = "404", description = "语料库不存在"),
            @ApiResponse(responseCode = "409", description = "BUNDLED 语料不支持")
    })
    @RequireRoles({UserRole.USER, UserRole.ADMIN, UserRole.SUPERADMIN})
    @GetMapping("/{key}/documents")
    public RagCorpusDocumentPageResponse listDocuments(
            @PathVariable @Parameter(description = "场景库 key") String key,
            @RequestParam(value = "status", required = false) @Parameter(description = "台账状态过滤") String status,
            @RequestParam(value = "keyword", required = false) @Parameter(description = "相对路径关键字") String keyword,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        CorpusDocumentPage result = ragCorpusAdminService.listDocuments(
                CorpusKey.of(key), status, keyword, page, pageSize);
        return RagCorpusDocumentPageResponse.from(result);
    }

    @Operation(summary = "批量解析文件")
    @PostMapping("/{key}/documents/parse")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse parseDocuments(
            @PathVariable String key,
            @Valid @RequestBody RagCorpusDocumentIdsRequest request) {
        CorpusDocumentActionResult result = ragCorpusAdminService.parseDocuments(
                CorpusKey.of(key), request.getIds());
        return RagCorpusDocumentActionResponse.from(result);
    }

    @Operation(summary = "解析所有待处理文件（UPLOADED）")
    @PostMapping("/{key}/documents/parse-pending")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse parsePending(@PathVariable String key) {
        return RagCorpusDocumentActionResponse.from(ragCorpusAdminService.parsePending(CorpusKey.of(key)));
    }

    @Operation(summary = "批量入库文件")
    @PostMapping("/{key}/documents/index")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse indexDocuments(
            @PathVariable String key,
            @Valid @RequestBody RagCorpusDocumentIdsRequest request) {
        CorpusDocumentActionResult result = ragCorpusAdminService.indexDocuments(
                CorpusKey.of(key), request.getIds());
        return RagCorpusDocumentActionResponse.from(result);
    }

    @Operation(summary = "入库所有待处理文件（PARSED）")
    @PostMapping("/{key}/documents/index-pending")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse indexPending(@PathVariable String key) {
        return RagCorpusDocumentActionResponse.from(ragCorpusAdminService.indexPending(CorpusKey.of(key)));
    }

    @Operation(summary = "全部重新入库")
    @PostMapping("/{key}/documents/reindex-all")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse reindexAll(@PathVariable String key) {
        return RagCorpusDocumentActionResponse.from(ragCorpusAdminService.reindexAll(CorpusKey.of(key)));
    }

    @Operation(summary = "重新解析单个文件")
    @PostMapping("/{key}/documents/{id}/reparse")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public RagCorpusDocumentActionResponse reparse(
            @PathVariable String key,
            @PathVariable @Parameter(description = "台账行 id") String id) {
        return RagCorpusDocumentActionResponse.from(ragCorpusAdminService.reparse(CorpusKey.of(key), id));
    }

    @Operation(summary = "删除单个文件")
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "删除成功"),
            @ApiResponse(responseCode = "404", description = "文件不存在"),
            @ApiResponse(responseCode = "409", description = "处理中或 BUNDLED 语料")
    })
    @DeleteMapping("/{key}/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDocument(@PathVariable String key, @PathVariable String id) {
        ragCorpusAdminService.deleteDocument(CorpusKey.of(key), id);
    }

    private static ChunkPolicy resolveChunkPolicy(String type, String paramsJson) {
        if (type == null || type.isBlank()) {
            return ChunkPolicy.of(ChunkPolicyType.GENERIC_TOKEN);
        }
        ChunkPolicyType policyType = ChunkPolicyType.fromPersisted(type);
        if (paramsJson == null || paramsJson.isBlank()) {
            return ChunkPolicy.of(policyType);
        }
        return new ChunkPolicy(policyType, paramsJson);
    }
}
