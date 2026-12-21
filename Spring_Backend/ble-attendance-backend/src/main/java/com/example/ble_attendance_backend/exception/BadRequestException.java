// 文件作用：业务参数/规则错误异常，由 RestExceptionHandler 统一映射为 HTTP 400 + ApiError JSON。
// 关联入口：各 Service 校验失败时抛出（如时间范围非法、口令错误等），Android 端 Repository.parseError 读取 message 展示。
package com.example.ble_attendance_backend.exception;

// 继承 RuntimeException（非受检异常），message 直接作为响应中的可读错误消息。
public class BadRequestException extends RuntimeException {
    public BadRequestException(String message) {
        super(message);
    }
}