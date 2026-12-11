package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.rag.eval.ManualEvalGoldCase;
import cn.com.vastbase.vastcortex.rag.eval.ManualEvalReport;
import cn.com.vastbase.vastcortex.rag.eval.ManualRetrieveEvalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * 手册检索 eval 管理端点（仅 {@code vast-cortex.rag.eval.enabled=true} 时注册）。
 */
@Tag(name = "RAG 手册 Eval", description = "固定金标跑 manual 检索（KnowledgeQuery + CONVERT_MANUAL），产出 hit@k / 噪声率。"
        + "需用户 JWT；默认关闭，仅 dev/local 显式打开。")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/rag/eval")
@ConditionalOnProperty(name = "vast-cortex.rag.eval.enabled", havingValue = "true")
public class RagManualEvalController {

    private final ManualRetrieveEvalService manualRetrieveEvalService;

    public RagManualEvalController(ManualRetrieveEvalService manualRetrieveEvalService) {
        this.manualRetrieveEvalService = manualRetrieveEvalService;
    }

    @Operation(summary = "跑手册检索金标 eval",
            description = "Body 可传金标数组；省略或空数组时读 classpath manual-eval/gold.json。"
                    + "内部逐条调用 KnowledgeRetrieve.search(manual)，返回明细与 hit_rate / noise_rate / passed。")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "eval 完成"),
            @ApiResponse(responseCode = "400", description = "金标非法"),
            @ApiResponse(responseCode = "401", description = "Admin token 缺失或无效")
    })
    @PostMapping(value = "/manual", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ManualEvalReport evaluateManual(@RequestBody(required = false) List<ManualEvalGoldCase> cases)
            throws IOException {
        if (cases == null || cases.isEmpty()) {
            return manualRetrieveEvalService.evaluateDefaultGold();
        }
        return manualRetrieveEvalService.evaluate(cases);
    }
}
