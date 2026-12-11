package cn.com.vastbase.vastcortex.auth.service;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.evaluation.service.EvaluationService;
import org.springframework.stereotype.Service;

/**
 * 管理面 API Key 编排：删除前校验是否仍绑定评测连接。
 */
@Service
public class ApiKeyAdminAppService {

    private static final String DELETE_BLOCKED_BY_EVALUATION =
            "api key project is bound to evaluation; unbind first";

    private final ApiKeyService apiKeyService;
    private final EvaluationService evaluationService;

    public ApiKeyAdminAppService(ApiKeyService apiKeyService, EvaluationService evaluationService) {
        this.apiKeyService = apiKeyService;
        this.evaluationService = evaluationService;
    }

    /**
     * 删除前校验（不改状态）。调用方须在清理 AgentState / 会话之后再 {@link #delete}。
     */
    public ApiKeyService.CreatedApiKey requireDeletable(String id) {
        ApiKeyService.CreatedApiKey found = apiKeyService.get(id);
        if (evaluationService.hasProjectBinding(found.getName())) {
            throw new VastCortexBadRequestException(DELETE_BLOCKED_BY_EVALUATION);
        }
        return found;
    }

    public void delete(String id) {
        requireDeletable(id);
        apiKeyService.delete(id);
    }
}
