package com.cycads.app.wallora.api.system;

import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理：HTTP 状态码由 {@link ErrorCode#httpStatus()} 决定，
 * 不在处理器里硬编码，避免新增错误码时漏改。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException e) {
        ErrorCode code = e.errorCode();
        // 4xx 属于可预期的业务失败记 WARN（不打印堆栈，trace 级别再展开）；5xx 记 ERROR 便于告警
        if (code.httpStatus() >= 500) {
            log.error("业务异常: code={}({}) status={} message={}",
                    code.name(), code.code(), code.httpStatus(), e.getMessage(), e);
        } else {
            log.warn("业务异常: code={}({}) status={} message={}",
                    code.name(), code.code(), code.httpStatus(), e.getMessage());
            log.trace("业务异常堆栈: code={}", code.name(), e);
        }
        return ResponseEntity.status(code.httpStatus())
                .body(ApiResponse.fail(code.code(), e.getMessage()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class})
    public ResponseEntity<ApiResponse<Void>> handleValidation(Exception e) {
        log.warn("请求参数校验失败: {}", e.getMessage());
        log.trace("请求参数校验失败堆栈", e);
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.BAD_REQUEST.code(), ErrorCode.BAD_REQUEST.message()));
    }

    /** 兜底：未迁移到模块异常工厂的 IllegalArgumentException 也按 400 处理，不暴露 500。 */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException e) {
        log.warn("非法请求参数: {}", e.getMessage());
        log.trace("非法请求参数堆栈", e);
        return ResponseEntity.badRequest()
                .body(ApiResponse.fail(ErrorCode.BAD_REQUEST.code(), ErrorCode.BAD_REQUEST.message()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleOther(Exception e) {
        log.error("未处理异常: type={} message={}", e.getClass().getSimpleName(), e.getMessage(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.fail(ErrorCode.INTERNAL.code(), ErrorCode.INTERNAL.message()));
    }
}
