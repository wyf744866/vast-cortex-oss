package cn.com.vastbase.vastcortex.publicapi;

import cn.com.vastbase.vastcortex.api.dto.PublicRagCorpusResponse;
import cn.com.vastbase.vastcortex.api.dto.RagSearchRequest;
import cn.com.vastbase.vastcortex.api.dto.RagSearchResponse;
import cn.com.vastbase.vastcortex.rag.publicapi.model.PublicRagCorpusSummary;
import cn.com.vastbase.vastcortex.rag.publicapi.service.PublicRagSearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

/**
 * 业务 API Key 面的本进程 MANAGED 语料列表与检索。
 * 鉴权复用 {@code ApiKeyInterceptor}；不要求 {@code X-End-User-Id}。
 */
@Tag(name = "Public RAG", description = "业务 API Key 检索本进程 enabled MANAGED 语料")
@RestController
@RequestMapping("/api/v1/public/rag")
public class PublicRagController {

    private final PublicRagSearchService publicRagSearchService;

    public PublicRagController(PublicRagSearchService publicRagSearchService) {
        this.publicRagSearchService = publicRagSearchService;
    }

    @Operation(summary = "列出可检索语料",
            description = "Bearer vc_…。仅返回 enabled 的 MANAGED 语料；无符合条件时返回空数组。")
    @GetMapping("/corpora")
    public List<PublicRagCorpusResponse> listCorpora() {
        List<PublicRagCorpusSummary> rows = publicRagSearchService.listCorpora();
        List<PublicRagCorpusResponse> out = new ArrayList<>();
        for (PublicRagCorpusSummary row : rows) {
            out.add(PublicRagCorpusResponse.from(row));
        }
        return out;
    }

    @Operation(summary = "检索单个语料",
            description = "Bearer vc_…。仅检索 enabled 的 MANAGED 语料；"
                    + "不存在、已禁用或 BUNDLED 统一 404。")
    @PostMapping("/search")
    public RagSearchResponse search(@Valid @RequestBody RagSearchRequest request) {
        return RagSearchResponse.from(publicRagSearchService.search(
                request.getCorpus(),
                request.getQuery(),
                request.getFilters(),
                request.getTopK()));
    }
}
