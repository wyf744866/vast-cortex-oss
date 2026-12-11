package cn.com.vastbase.vastcortex.gateway;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/v1/chat/completions")
public class ModelGatewayController {

    private final ModelGatewayProxy modelGatewayProxy;

    public ModelGatewayController(ModelGatewayProxy modelGatewayProxy) {
        this.modelGatewayProxy = modelGatewayProxy;
    }

    /**
     * 返回类型必须是 {@code CompletableFuture<?>}（不能写成 ResponseEntity 泛型）：
     * future 完成后的异步重派发只有运行时类型可用（泛型擦除），流式分支返回的
     * StreamingResponseBody 靠它命中 StreamingResponseBodyReturnValueHandler；
     * 若声明为 {@code CompletableFuture<ResponseEntity<?>>}，重派发会落到
     * HttpEntityMethodProcessor 用消息转换器序列化 lambda，报 No converter 500。
     */
    @PostMapping
    public CompletableFuture<?> complete(HttpServletRequest request, HttpServletResponse response) {
        return modelGatewayProxy.proxy(request, response);
    }
}
