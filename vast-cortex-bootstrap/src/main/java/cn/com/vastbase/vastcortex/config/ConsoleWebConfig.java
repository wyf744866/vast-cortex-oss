package cn.com.vastbase.vastcortex.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;
import org.springframework.web.servlet.resource.ResourceResolverChain;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 同源托管控制台 SPA：{@code /console/} + history fallback；
 * {@code index.html} no-cache，{@code assets/**} 长缓存。
 */
@Configuration
public class ConsoleWebConfig implements WebMvcConfigurer {

    private static final String CONSOLE_PREFIX = "/console";
    private static final String CONSOLE_ROOT = "/console/";
    private static final String CONSOLE_PATTERN = "/console/**";
    private static final String ASSETS_PATTERN = "/console/assets/**";
    private static final String CLASSPATH_CONSOLE = "classpath:/static/console/";
    private static final String CLASSPATH_ASSETS = "classpath:/static/console/assets/";
    private static final String INDEX_RESOURCE = "/static/console/index.html";
    private static final String ASSETS_PREFIX = "assets/";
    private static final long ASSETS_MAX_AGE_DAYS = 365L;

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addRedirectViewController(CONSOLE_PREFIX, CONSOLE_ROOT);
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler(ASSETS_PATTERN)
                .addResourceLocations(CLASSPATH_ASSETS)
                .setCacheControl(CacheControl.maxAge(ASSETS_MAX_AGE_DAYS, TimeUnit.DAYS)
                        .cachePublic()
                        .immutable());

        registry.addResourceHandler(CONSOLE_ROOT, CONSOLE_PATTERN)
                .addResourceLocations(CLASSPATH_CONSOLE)
                .setCacheControl(CacheControl.noCache())
                .resourceChain(true)
                .addResolver(new ConsoleSpaResourceResolver());
    }

    /**
     * 真实文件原样返回；未命中且非 assets 时回退 index.html（供 Vue history 路由）。
     * index 不存在时返回 null（404），避免空 ClassPathResource 把缺前端伪装成可服务页面。
     */
    static final class ConsoleSpaResourceResolver extends PathResourceResolver {

        @Override
        public Resource resolveResource(HttpServletRequest request,
                                        String requestPath,
                                        List<? extends Resource> locations,
                                        ResourceResolverChain chain) {
            Resource matched = super.resolveResource(request, requestPath, locations, chain);
            if (matched != null) {
                return matched;
            }
            if (requestPath != null && requestPath.startsWith(ASSETS_PREFIX)) {
                return null;
            }
            Resource index = new ClassPathResource(INDEX_RESOURCE);
            if (!index.exists() || !index.isReadable()) {
                return null;
            }
            return index;
        }

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            if (resourcePath == null || resourcePath.isBlank() || "/".equals(resourcePath)) {
                Resource index = location.createRelative("index.html");
                if (index.exists() && index.isReadable()) {
                    return index;
                }
                return null;
            }
            return super.getResource(resourcePath, location);
        }
    }
}
