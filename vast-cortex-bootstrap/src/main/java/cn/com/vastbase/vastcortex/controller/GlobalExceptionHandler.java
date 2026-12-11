package cn.com.vastbase.vastcortex.controller;

import cn.com.vastbase.vastcortex.common.exception.VastCortexException;
import cn.com.vastbase.vastcortex.interceptor.HttpAccessLogFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String RESPONSE_ERROR_KEY = "error";
    private static final String RESPONSE_MESSAGE_KEY = "message";
    private static final String ERROR_BAD_REQUEST = "bad_request";
    private static final String ERROR_NOT_FOUND = "not_found";
    private static final String ERROR_INTERNAL = "internal_error";
    private static final String MESSAGE_INTERNAL = "Internal server error";
    private static final String MESSAGE_NOT_FOUND = "Resource not found";
    private static final String HTTP_ERROR_LOG =
            "http error: method={}, uri={}, status={}, error={}, message={}";
    private static final String HTTP_ERROR_LOG_WITH_CAUSE =
            "http error: method={}, uri={}, status={}, error={}, message={}, cause={}";
    private static final int HTTP_UNAUTHORIZED = HttpStatus.UNAUTHORIZED.value();
    private static final int HTTP_BAD_REQUEST = HttpStatus.BAD_REQUEST.value();
    private static final int HTTP_NOT_FOUND = HttpStatus.NOT_FOUND.value();
    private static final int HTTP_CONNECTIVITY_FAILED = HttpStatus.UNPROCESSABLE_ENTITY.value();
    private static final int HTTP_SERVER_ERROR = HttpStatus.INTERNAL_SERVER_ERROR.value();

    @ExceptionHandler(VastCortexException.class)
    public ResponseEntity<Map<String, Object>> handleVastCortex(VastCortexException ex, HttpServletRequest request) {
        int status = ex.getErrorCode().getHttpStatus();
        String error = ex.getErrorCode().name().toLowerCase();
        logVastCortex(ex, request, status, error);
        return errorBody(status, error, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> validation(MethodArgumentNotValidException ex,
                                                          HttpServletRequest request) {
        String message = "validation failed";
        List<FieldError> errors = ex.getBindingResult().getFieldErrors();
        if (!errors.isEmpty()) {
            FieldError err = errors.get(0);
            message = err.getField() + " " + err.getDefaultMessage();
        }
        return warnAndRespond(request, HTTP_BAD_REQUEST, ERROR_BAD_REQUEST, message);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> unreadable(HttpMessageNotReadableException ex,
                                                          HttpServletRequest request) {
        String detail = ex.getMostSpecificCause().getMessage();
        if (detail == null || detail.isBlank()) {
            detail = "malformed request body";
        }
        return warnAndRespond(request, HTTP_BAD_REQUEST, ERROR_BAD_REQUEST, detail);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, Object>> uploadTooLarge(MaxUploadSizeExceededException ex,
                                                              HttpServletRequest request) {
        return warnAndRespond(request, HTTP_BAD_REQUEST, ERROR_BAD_REQUEST,
                "upload exceeds configured size limit");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoResource(NoResourceFoundException ex,
                                                                HttpServletRequest request) {
        return warnAndRespond(request, HTTP_NOT_FOUND, ERROR_NOT_FOUND, MESSAGE_NOT_FOUND);
    }

    /**
     * SSE / 异步请求中客户端主动断开（停止生成、关页、断网）。
     * 不是服务端故障：只记 debug，不再走 500。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncClientGone(AsyncRequestNotUsableException ex, HttpServletRequest request) {
        log.debug(
                "client disconnected async request: method={}, uri={}, message={}",
                request.getMethod(),
                HttpAccessLogFilter.requestUri(request),
                ex.getMessage());
    }

    /**
     * Tomcat ClientAbort / 底层 Broken pipe 等 IO 断开，同样降级为 debug。
     * 客户端已断连时不要写响应体（void），避免二次写失败。
     */
    @ExceptionHandler(IOException.class)
    public Object handleIoException(IOException ex, HttpServletRequest request) {
        if (isClientAbort(ex)) {
            log.debug(
                    "client aborted connection: method={}, uri={}, message={}",
                    request.getMethod(),
                    HttpAccessLogFilter.requestUri(request),
                    ex.getMessage());
            return null;
        }
        errorHttpError(request, HTTP_SERVER_ERROR, ERROR_INTERNAL, MESSAGE_INTERNAL, ex);
        return errorBody(HTTP_SERVER_ERROR, ERROR_INTERNAL, MESSAGE_INTERNAL);
    }

    @ExceptionHandler(Exception.class)
    public Object handleUnexpected(Exception ex, HttpServletRequest request) {
        if (isClientAbort(ex)) {
            log.debug(
                    "client disconnected: method={}, uri={}, message={}",
                    request.getMethod(),
                    HttpAccessLogFilter.requestUri(request),
                    ex.getMessage());
            return null;
        }
        errorHttpError(request, HTTP_SERVER_ERROR, ERROR_INTERNAL, MESSAGE_INTERNAL, ex);
        return errorBody(HTTP_SERVER_ERROR, ERROR_INTERNAL, MESSAGE_INTERNAL);
    }

    private static boolean isClientAbort(Throwable ex) {
        Throwable cur = ex;
        while (cur != null) {
            if (cur instanceof AsyncRequestNotUsableException) {
                return true;
            }
            String name = cur.getClass().getName();
            if (name.endsWith("ClientAbortException")) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase();
                if (lower.contains("broken pipe")
                        || lower.contains("connection reset")
                        || lower.contains("disconnected client")) {
                    return true;
                }
            }
            cur = cur.getCause();
        }
        return false;
    }

    private static void logVastCortex(VastCortexException ex, HttpServletRequest request, int status, String error) {
        if (status == HTTP_UNAUTHORIZED) {
            return;
        }
        String message = ex.getMessage();
        if (status >= HTTP_SERVER_ERROR) {
            errorHttpError(request, status, error, message, ex);
            return;
        }
        if (status == HTTP_CONNECTIVITY_FAILED && ex.getCause() != null) {
            log.warn(HTTP_ERROR_LOG_WITH_CAUSE,
                    request.getMethod(), HttpAccessLogFilter.requestUri(request),
                    status, error, message, ex.getCause().toString());
            return;
        }
        warnHttpError(request, status, error, message);
    }

    private static ResponseEntity<Map<String, Object>> warnAndRespond(HttpServletRequest request,
                                                                      int status,
                                                                      String error,
                                                                      String message) {
        warnHttpError(request, status, error, message);
        return errorBody(status, error, message);
    }

    private static void warnHttpError(HttpServletRequest request, int status, String error, String message) {
        log.warn(HTTP_ERROR_LOG,
                request.getMethod(), HttpAccessLogFilter.requestUri(request),
                status, error, message);
    }

    private static void errorHttpError(HttpServletRequest request,
                                       int status,
                                       String error,
                                       String message,
                                       Throwable ex) {
        log.error(HTTP_ERROR_LOG,
                request.getMethod(), HttpAccessLogFilter.requestUri(request),
                status, error, message, ex);
    }

    private static ResponseEntity<Map<String, Object>> errorBody(int status, String error, String message) {
        return ResponseEntity.status(status)
                .body(Map.of(RESPONSE_ERROR_KEY, error, RESPONSE_MESSAGE_KEY, message));
    }
}
