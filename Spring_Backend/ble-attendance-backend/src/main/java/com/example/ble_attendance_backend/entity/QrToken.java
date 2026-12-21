// 文件作用：动态二维码令牌实体，对应 session_qr_tokens 表；每个 token 绑定一个场次并带过期时间，token 列唯一。
// 关联入口：AttendanceService 生成/校验动态二维码（QR 模式）时创建与查询；AttendanceController 的 /qr 接口把 payload 返回给教师端。
package com.example.ble_attendance_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

// 实体映射：token 唯一且长度 80；expiresAt 过期时间；createdAt 不可更新。
/** 动态二维码令牌：与班级场次绑定，有过期时间；仅教师端接口可获取。 */
@Entity
@Table(name = "session_qr_tokens")
public class QrToken {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "session_id", nullable = false)
    private AttendanceSession session;

    @Column(nullable = false, unique = true, length = 80)
    private String token;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

// 无参构造供 JPA 使用；业务构造器直接接收已计算好的 token 与过期时间。
    protected QrToken() {
    }

    public QrToken(AttendanceSession session, String token, Instant expiresAt, Instant createdAt) {
        this.session = session;
        this.token = token;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

// getter 组。
    public Long getId() { return id; }
    public AttendanceSession getSession() { return session; }
    public String getToken() { return token; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }

// isValidAt：当前时间早于过期时间即有效。
    public boolean isValidAt(Instant now) {
        return now.isBefore(expiresAt);
    }
}
