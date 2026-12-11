package cn.com.vastbase.vastcortex.interceptor;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册鉴权拦截器：
 * <ul>
 *   <li>{@link DualAuthInterceptor} → {@code /api/v1/admin/models}、
 *       {@code /api/v1/admin/models/**}（JWT 或业务 API Key）</li>
 *   <li>{@link AdminJwtInterceptor} → {@code /api/v1/admin/**}（排除 models）与
 *       {@code /api/v1/agent/**}（仅控制台 JWT，「测一测」联调）</li>
 *   <li>{@link RoleGateInterceptor} → 与上两者相同路径，在其后校验 {@link RequireRoles}
 *       （API Key 路径不套角色门禁）</li>
 *   <li>{@link ApiKeyInterceptor} → {@code /api/v1/**} 与模型网关 {@code /v1/chat/completions}、
 *       {@code /v1/embeddings}、{@code /v1/rerank}、{@code /ocr}（含 SDK 拼出的
 *       {@code /ocr/v1/chat/completions}）、{@code /v1/models}，排除 auth、整棵 admin 与 agent</li>
 * </ul>
 */
@Configuration
public class AuthWebConfig implements WebMvcConfigurer {

    private static final String ADMIN_MODELS = "/api/v1/admin/models";
    private static final String ADMIN_MODELS_TREE = "/api/v1/admin/models/**";
    private static final String ADMIN_API_TREE = "/api/v1/admin/**";
    private static final String AGENT_API = "/api/v1/agent/**";
    private static final String MODEL_GATEWAY = "/v1/chat/completions";
    private static final String EMBEDDINGS_GATEWAY = "/v1/embeddings";
    private static final String RERANK_GATEWAY = "/v1/rerank";
    /** 直 POST。base 配成 {@code …/ocr} 时，调用方补 {@code /v1} 后再拼 chat completions。 */
    private static final String OCR_GATEWAY = "/ocr";
    private static final String OCR_GATEWAY_CHAT = "/ocr/v1/chat/completions";
    private static final String MODEL_CATALOG = "/v1/models";
    private static final String HEALTH = "/api/v1/health";

    private final AdminJwtInterceptor adminJwtInterceptor;
    private final DualAuthInterceptor dualAuthInterceptor;
    private final ApiKeyInterceptor apiKeyInterceptor;
    /** 无状态，直接实例化，避免各 WebMvcTest 额外 @Import。 */
    private final RoleGateInterceptor roleGateInterceptor = new RoleGateInterceptor();

    public AuthWebConfig(
            AdminJwtInterceptor adminJwtInterceptor,
            DualAuthInterceptor dualAuthInterceptor,
            ApiKeyInterceptor apiKeyInterceptor) {
        this.adminJwtInterceptor = adminJwtInterceptor;
        this.dualAuthInterceptor = dualAuthInterceptor;
        this.apiKeyInterceptor = apiKeyInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(dualAuthInterceptor)
                .addPathPatterns(ADMIN_MODELS, ADMIN_MODELS_TREE);
        registry.addInterceptor(adminJwtInterceptor)
                .addPathPatterns(ADMIN_API_TREE, AGENT_API)
                .excludePathPatterns(ADMIN_MODELS, ADMIN_MODELS_TREE);
        // 须在 JWT / DualAuth 之后：依赖 CurrentUser / AUTH_MODE
        registry.addInterceptor(roleGateInterceptor)
                .addPathPatterns(ADMIN_API_TREE, AGENT_API);
        registry.addInterceptor(apiKeyInterceptor)
                .addPathPatterns("/api/v1/**", MODEL_GATEWAY, EMBEDDINGS_GATEWAY, RERANK_GATEWAY,
                        OCR_GATEWAY, OCR_GATEWAY_CHAT, MODEL_CATALOG)
                .excludePathPatterns("/api/v1/auth/**", "/api/v1/admin/**", AGENT_API, HEALTH);
    }
}
