// 文件作用：用户角色枚举：TEACHER 教师、STUDENT 学生；数据库与接口 JSON 均使用枚举名字符串。
// 关联入口：User.role、RegisterRequest.role、UserService 注册与登录返回角色。
package com.example.ble_attendance_backend.entity;

// 角色取值：教师可建班/发起签到/审批/统计；学生可入班/签到/请假/补签。
public enum Role {
    TEACHER,
    STUDENT
}