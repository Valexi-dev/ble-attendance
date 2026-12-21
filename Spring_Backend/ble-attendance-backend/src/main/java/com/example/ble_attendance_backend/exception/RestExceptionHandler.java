// 文件作用：全局 REST 异常处理器（@RestControllerAdvice），把业务异常、参数校验异常、数据库约束异常与未知异常统一转换为 ApiError JSON 响应。
// 关联入口：所有 Controller 抛出的异常都会经过这里；Android 端 Repository.parseError 解析响应体 message 字段并按状态码给出本地化提示。
package com.example.ble_attendance_backend.exception;

import com.example.ble_attendance_backend.dto.ApiError;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// @RestControllerAdvice：拦截 Controller 抛出的异常；各 @ExceptionHandler 方法按异常类型匹配并返回对应 HTTP 状态码。
@RestControllerAdvice
public class RestExceptionHandler {
// 参数校验失败（@Valid/@NotNull 等触发 MethodArgumentNotValidException）-> 400，fieldErrors 汇总字段名到消息（同字段多错误保留第一个）。
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fieldErrors = exception.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(FieldError::getField, FieldError::getDefaultMessage, (first, second) -> first));
        return ResponseEntity.badRequest().body(new ApiError(
                java.time.Instant.now(), 400, "Bad Request", "Request validation failed", fieldErrors));
    }

// 业务异常到状态码映射：BadRequest 400、Unauthorized 401、Forbidden 403、NotFound 404、Conflict 409。
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ApiError> handleBadRequest(BadRequestException exception) {
        return response(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ApiError> handleUnauthorized(UnauthorizedException exception) {
        return response(HttpStatus.UNAUTHORIZED, exception.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ApiError> handleForbidden(ForbiddenException exception) {
        return response(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiError> handleConflict(ConflictException exception) {
        return response(HttpStatus.CONFLICT, exception.getMessage());
    }

// 数据库完整性/唯一约束冲突（DataIntegrityViolationException）-> 409 通用冲突消息，避免泄露 SQL 细节。
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataConflict() {
        return response(HttpStatus.CONFLICT, "The request conflicts with existing data");
    }

// 兜底异常 -> 500 通用错误消息，不向客户端暴露堆栈。
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpectedException() {
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected server error occurred");
    }

// response：统一构造 ApiError 响应体（时间戳由 ApiError.of 填充）。
    private ResponseEntity<ApiError> response(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ApiError.of(status.value(), status.getReasonPhrase(), message));
    }
}