package cn.com.vastbase.vastcortex.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * springdoc / OpenAPI 文档配置。
 * <p>
 * 声明两套 Bearer 方案，<b>不</b>在 OpenAPI 根节点默认套用 SecurityRequirement：
 * <ul>
 *   <li>{@code bearerAuth}：管理面用户 JWT（登录后获得）</li>
 *   <li>{@code apiKeyAuth}：业务面 API Key（控制台 API Keys 页创建）</li>
 * </ul>
 * 管理面 controller 用 {@code @SecurityRequirement(name = "bearerAuth")}；
 * {@code /api/v1/admin/models/**} 同时声明 {@code bearerAuth} 与 {@code apiKeyAuth}（JWT 或业务 Key）；
 * 业务面（convert / agent）用 {@code apiKeyAuth}。
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("VastCortex Agent API")
                        .description("数据库 DDL 转换（SQL Convert）、AI 模型 / RAG 索引管理、Agent 会话骨架与 Skill / Memory 管理接口。"
                                + "管理面 /api/v1/admin/** 需用户 JWT；"
                                + "/api/v1/admin/models/** 另接受业务 API Key；"
                                + "业务面（convert / agent 等）需 API Key；"
                                + "登录 POST /api/v1/auth/login 公开；"
                                + "修改自身密码 POST /api/v1/admin/me/password。")
                        .version("1.0"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")
                                        .in(SecurityScheme.In.HEADER)
                                        .name("Authorization")
                                        .description("管理面 JWT：POST /api/v1/auth/login 获取"))
                        .addSecuritySchemes("apiKeyAuth",
                                new SecurityScheme()
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("API Key")
                                        .in(SecurityScheme.In.HEADER)
                                        .name("Authorization")
                                        .description("业务面 API Key：控制台 API Keys 页创建，Bearer 明文 Key")));
    }
}
