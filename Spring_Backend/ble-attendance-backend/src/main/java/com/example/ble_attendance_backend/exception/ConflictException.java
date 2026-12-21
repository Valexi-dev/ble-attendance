// 文件作用：资源状态冲突异常（重复操作/状态不允许），映射为 HTTP 409 + ApiError JSON。
// 关联入口：注册邮箱已存在、重复入班、重复审批、场次状态冲突等场景抛出；Android 端 checkIn 按 409 区分请假/人工更正/无场次。
package com.example.ble_attendance_backend.exception;

// 非受检异常，携带具体冲突原因消息。
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}