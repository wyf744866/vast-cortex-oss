package cn.com.vastbase.vastcortex.gateway;

import cn.com.vastbase.vastcortex.auth.entity.ApiKeyRecord;
import cn.com.vastbase.vastcortex.auth.service.ApiKeyService;
import cn.com.vastbase.vastcortex.auth.service.JwtService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 锁 ModelGatewayController 的 MVC 异步派发契约（单测直调 service 层不过派发，
 * 当年 No converter 500 因此逃过全绿）。流式成功分支的 future 完成值必须是裸
 * StreamingResponseBody：若把 lambda 包回 ResponseEntity（修复前代码即如此），
 * 重派发会落到 HttpEntityMethodProcessor 用消息转换器序列化 lambda 报 No converter，
 * 流式用例变 500 红。已实测：仅改 Controller 泛型签名而不包裹运行时值不会红
 * （重派发按运行时类型选 handler），包裹才是真实触发条件。
 */
@WebMvcTest(controllers = ModelGatewayController.class)
class ModelGatewayControllerTest {

    private static final String TEST_KEY = "sk-test";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ModelGatewayProxy modelGatewayProxy;

    // @WebMvcTest 切片会实例化 HandlerInterceptor 组件，mock 掉其依赖（鉴权与本测试无关）
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private ApiKeyService apiKeyService;

    @BeforeEach
    void allowApiKeyAuth() {
        // AuthWebConfig 对 /v1/chat/completions 挂了 ApiKeyInterceptor，mock 放行
        doReturn(new ApiKeyRecord("id", "test", TEST_KEY, Instant.now()))
                .when(apiKeyService).requireValid(TEST_KEY);
    }

    @Test
    void asyncDispatchServesSseFromBareStreamingResponseBody() throws Exception {
        // body 由 MVC 异步线程写出，countDown→await 建立 happens-before，断言不依赖线程调度
        CountDownLatch bodyWritten = new CountDownLatch(1);
        doAnswer(invocation -> {
            // 复刻 forwardStream 的成功分支：响应头写回 response，body 以裸 StreamingResponseBody 完成 future
            HttpServletResponse response = invocation.getArgument(1);
            response.setStatus(200);
            response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
            return CompletableFuture.completedFuture(
                    (StreamingResponseBody) out -> {
                        out.write("data: [DONE]\n\n".getBytes(StandardCharsets.UTF_8));
                        bodyWritten.countDown();
                    });
        }).when(modelGatewayProxy).proxy(any(), any());

        MvcResult mvcResult = mockMvc.perform(
                        post("/v1/chat/completions").header(AUTHORIZATION, "Bearer " + TEST_KEY))
                .andExpect(request().asyncStarted())
                .andReturn();
        // 等 Callable/DeferredResult 完成后再 asyncDispatch，避免套件并发时 body 尚未写出
        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM));
        assertTrue(bodyWritten.await(5, TimeUnit.SECONDS), "streaming body 未在 5s 内写出");
        assertEquals("data: [DONE]\n\n", mvcResult.getResponse().getContentAsString());
    }

    @Test
    void asyncDispatchServesJsonFromResponseEntity() throws Exception {
        // proxy 返回 CompletableFuture<?>，通配符捕获下 thenReturn 不适用，用 doReturn
        doReturn(CompletableFuture.completedFuture(
                ResponseEntity.ok()
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"ok\":true}".getBytes(StandardCharsets.UTF_8))))
                .when(modelGatewayProxy).proxy(any(), any());

        MvcResult mvcResult = mockMvc.perform(
                        post("/v1/chat/completions").header(AUTHORIZATION, "Bearer " + TEST_KEY))
                .andExpect(request().asyncStarted())
                .andReturn();
        mvcResult.getAsyncResult();

        mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"ok\":true}"));
    }
}
