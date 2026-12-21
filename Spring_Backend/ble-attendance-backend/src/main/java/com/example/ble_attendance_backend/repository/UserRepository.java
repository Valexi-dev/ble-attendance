// 文件作用：用户数据访问接口，除 JpaRepository 通用 CRUD 外提供按邮箱忽略大小写查询。
// 关联入口：UserService（登录/注册查重与资料查询）、TestUserDataInitializer（测试账号查重）。
package com.example.ble_attendance_backend.repository;

import com.example.ble_attendance_backend.entity.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

// findByEmailIgnoreCase：邮箱唯一但不区分大小写，登录与注册查重都使用该方法。
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
}
