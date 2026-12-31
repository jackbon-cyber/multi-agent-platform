// d:\myproject\multi-agent-platform\src\main\java\com\example\border\map\api\GlobalExceptionHandler.java
package com.example.border.map.api;

import com.example.border.map.api.error.ErrorResponse;
import com.example.border.map.application.error.PlatformException;
import com.example.border.map.shared.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 把异常翻译成统一错误信封。
 *
 * <p>兜底分支之所以只返回固定文案，是因为异常消息里经常夹带 SQL、类名或用户数据；
 * 这些信息进日志可以，进响应就是信息泄露。真正排查靠 requestId 去日志里找。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 处理已知的业务失败。
     *
     * @param exception 应用异常
     * @param request   当前请求
     * @return 错误信封
     */
    @ExceptionHandler(PlatformException.class)
    public ResponseEntity<ErrorResponse> handlePlatformException(PlatformException exception,
                                                                 HttpServletRequest request) {
        ErrorCode errorCode = exception.errorCode();
        return ResponseEntity.status(errorCode.httpStatus())
                .body(ErrorResponse.of(errorCode, exception.getMessage(), currentRequestId()));
    }

    /**
     * 处理参数校验失败。
     *
     * @param exception 校验异常
     * @param request   当前请求
     * @return 错误信封
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException exception,
                                                          HttpServletRequest request) {
        String field = exception.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField())
                .orElse("request");
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.httpStatus())
                .body(ErrorResponse.of(ErrorCode.VALIDATION_FAILED,
                        "invalid field: " + field, currentRequestId()));
    }

    /**
     * 处理非法参数（如非法游标）。
     *
     * @param exception 参数异常
     * @param request   当前请求
     * @return 错误信封
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException exception,
                                                               HttpServletRequest request) {
        return ResponseEntity.status(ErrorCode.VALIDATION_FAILED.httpStatus())
                .body(ErrorResponse.of(ErrorCode.VALIDATION_FAILED, exception.getMessage(), currentRequestId()));
    }

    /**
     * 未匹配到任何端点（包括未装配的可选能力端点）统一 404。
     *
     * <p>Spring 默认抛 NoResourceFoundException；若落到兜底分支会变成 500，
     * 调用方无法区分"功能未启用"与"服务故障"。路径本身不回显，避免信息泄露。</p>
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NoResourceFoundException exception,
                                                        HttpServletRequest request) {
        return ResponseEntity.status(404)
                .body(ErrorResponse.of(ErrorCode.AGENT_NOT_FOUND, "resource not found", currentRequestId()));
    }

    /**
     * 兜底：记录完整堆栈，但只对外给出固定文案。
     *
     * @param exception 未预期异常
     * @param request   当前请求
     * @return 错误信封
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception exception, HttpServletRequest request) {
        LOGGER.error("unexpected failure handling request {}", request.getRequestURI(), exception);
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.httpStatus())
                .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR, "internal error", currentRequestId()));
    }

    private static String currentRequestId() {
        String requestId = MDC.get(RequestIdFilter.REQUEST_ID_MDC_KEY);
        return requestId == null ? "" : requestId;
    }
}
