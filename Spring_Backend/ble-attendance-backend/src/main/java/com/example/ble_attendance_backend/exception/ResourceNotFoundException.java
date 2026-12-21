// 文件作用：资源不存在异常，映射为 HTTP 404 + ApiError JSON。
// 关联入口：班级/场次/用户/请假/申诉/考勤记录不存在或邀请码无效时抛出；Android 端按 404 给出相应提示。
package com.example.ble_attendance_backend.exception;

// 非受检异常，message 说明缺失的资源。
public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }
}