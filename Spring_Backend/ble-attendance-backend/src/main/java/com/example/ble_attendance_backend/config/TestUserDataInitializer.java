// 文件作用：启动时自动补种测试账号（10 个教师账号与 100 个学生账号，按序号生成邮箱并使用相同初始密码），仅在账号缺失时创建，便于演示与答辩。
// 关联入口：CommandLineRunner 在应用启动完成后执行；createIfMissing 按邮箱忽略大小写判断已存在则不重复创建，便于演示与答辩。
package com.example.ble_attendance_backend.config;

import com.example.ble_attendance_backend.entity.Role;
import com.example.ble_attendance_backend.entity.User;
import com.example.ble_attendance_backend.repository.UserRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 测试数据初始化配置：仅在账号不存在时插入，不会覆盖用户改过的密码或资料。
@Configuration
public class TestUserDataInitializer {
// seedTestUsers：循环创建 10 个教师与 100 个学生测试账号；User 构造器会把 name 默认设为邮箱 @ 前部分。
    @Bean
    CommandLineRunner seedTestUsers(UserRepository userRepository) {
        return args -> {
            for (int index = 1; index <= 10; index++) {
                createIfMissing(userRepository, "teacher" + index + "@gmail.com", Role.TEACHER);
            }
            for (int index = 1; index <= 100; index++) {
                createIfMissing(userRepository, "student" + index + "@gmail.com", Role.STUDENT);
            }
        };
    }

// createIfMissing：查询邮箱（忽略大小写），不存在才保存新用户。
    private void createIfMissing(UserRepository userRepository, String email, Role role) {
        if (userRepository.findByEmailIgnoreCase(email).isEmpty()) {
            userRepository.save(new User(email, "password123", role));
        }
    }
}