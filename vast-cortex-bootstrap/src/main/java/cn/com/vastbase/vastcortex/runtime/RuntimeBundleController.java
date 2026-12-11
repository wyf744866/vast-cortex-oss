package cn.com.vastbase.vastcortex.runtime;

import cn.com.vastbase.vastcortex.service.RuntimeBundleService;

import cn.com.vastbase.vastcortex.api.dto.RuntimeBundleResponse;
import cn.com.vastbase.vastcortex.interceptor.ApiKeyAuditSupport;
import cn.com.vastbase.vastcortex.support.PublicApiBaseResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/runtime")
public class RuntimeBundleController {

    private final RuntimeBundleService runtimeBundleService;
    private final PublicApiBaseResolver publicApiBaseResolver;

    public RuntimeBundleController(RuntimeBundleService runtimeBundleService,
                                   PublicApiBaseResolver publicApiBaseResolver) {
        this.runtimeBundleService = runtimeBundleService;
        this.publicApiBaseResolver = publicApiBaseResolver;
    }

    @GetMapping
    public ResponseEntity<RuntimeBundleResponse> get(
            @RequestParam(value = "revision", required = false) Long revision,
            HttpServletRequest request) {
        if (runtimeBundleService.unchanged(revision)) {
            return ResponseEntity.noContent().build();
        }
        String project = ApiKeyAuditSupport.projectOf(request);
        String gatewayBase = publicApiBaseResolver.resolveGatewayBase(request);
        return ResponseEntity.ok(runtimeBundleService.load(project, gatewayBase));
    }
}
