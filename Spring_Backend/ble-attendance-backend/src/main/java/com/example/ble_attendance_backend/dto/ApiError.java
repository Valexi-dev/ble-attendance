// 文件作用：统一错误响应体：时间戳、HTTP 状态码、错误短语、可读消息与字段校验错误映射。
// 关联入口：RestExceptionHandler 把业务异常与参数校验异常转为该结构返回给 Android 端（Repository.parseError 读取 message 字段）。
package com.example.ble_attendance_backend.dto;

import java.time.Instant;
import java.util.Map;

// ApiError：fieldErrors 为字段名到校验消息的映射（无字段错误时为空 Map）。
public record ApiError(Instant timestamp, int status, String error, String message, Map<String, String> fieldErrors) {
// of：无字段错误的快捷工厂，自动填充当前时间。
    public static ApiError of(int status, String error, String message) {
        return new ApiError(Instant.now(), status, error, message, Map.of());
    }
}