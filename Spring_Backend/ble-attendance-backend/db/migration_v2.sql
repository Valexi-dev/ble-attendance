-- ============================================================
-- 课堂考勤系统 方案B 增量迁移脚本（MySQL 8.x）
--
-- 说明：
-- 1. 建议在升级后端前先备份数据库，并由 DBA/部署人员手工执行本脚本一次。
-- 2. 脚本可重复执行：通过 information_schema 判断列/表/枚举是否已存在。
-- 3. 老数据兼容：
--    - users.new 字段全部可空，老账号回退到原 name/email；
--    - classrooms.join_open 为 NULL 时按“允许自由入班”处理；
--    - attendance_sessions.check_in_mode 为 NULL 时按 NORMAL；
--    - attendance_sessions.allow_makeup 为 NULL 时按允许补签；
--    - 旧 attendance_records.status 枚举若为 ENUM，需要扩充 LEAVE。
-- 4. 若后端使用 Hibernate ddl-auto=update，可先执行本脚本再启动，
--    也可先启动让 Hibernate 建新表/新列后再单独执行状态枚举扩充部分。
-- 5. 删除班级的外键顺序：makeup_appeals / session_qr_tokens / leave_requests
--    -> attendance_records -> attendance_sessions -> classroom_members -> classrooms。
-- ============================================================

-- 文件作用：方案 B 增量迁移脚本主体：通过存储过程 apply_attendance_v2 幂等补齐个人资料字段、入班开关、签到规则字段、首次签到/更正字段、状态枚举 LEAVE，并新建请假/补签/二维码令牌三张表。
-- 执行方式：先备份数据库，再由部署人员在目标库执行本脚本一次；末尾 CALL 调用存储过程并删除临时存储过程。
DELIMITER $$

DROP PROCEDURE IF EXISTS apply_attendance_v2 $$

CREATE PROCEDURE apply_attendance_v2()
BEGIN
    -- ---------- users: 个人中心字段 ----------
-- users 表：新增个人中心字段 avatar/student_no/major/admin_class（均可空，兼容老账号）。
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'avatar') THEN
        ALTER TABLE users ADD COLUMN avatar VARCHAR(64) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'student_no') THEN
        ALTER TABLE users ADD COLUMN student_no VARCHAR(64) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'major') THEN
        ALTER TABLE users ADD COLUMN major VARCHAR(120) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users' AND COLUMN_NAME = 'admin_class') THEN
        ALTER TABLE users ADD COLUMN admin_class VARCHAR(120) NULL;
    END IF;

    -- ---------- classrooms: 自由入班开关 ----------
-- classrooms 表：join_open 控制是否允许学生凭邀请码自由入班（NULL 按允许处理）。
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'classrooms' AND COLUMN_NAME = 'join_open') THEN
        ALTER TABLE classrooms ADD COLUMN join_open BIT(1) NULL DEFAULT b'1';
    END IF;

    -- ---------- attendance_sessions: 签到规则 ----------
-- attendance_sessions 表：新增签到模式 check_in_mode、数字口令 check_in_code、允许提前签到分钟数、迟到阈值分钟数、是否允许补签，并回填 NULL 旧数据默认值。
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_sessions' AND COLUMN_NAME = 'check_in_mode') THEN
        ALTER TABLE attendance_sessions ADD COLUMN check_in_mode VARCHAR(20) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_sessions' AND COLUMN_NAME = 'check_in_code') THEN
        ALTER TABLE attendance_sessions ADD COLUMN check_in_code VARCHAR(8) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_sessions' AND COLUMN_NAME = 'allow_early_minutes') THEN
        ALTER TABLE attendance_sessions ADD COLUMN allow_early_minutes INT NULL DEFAULT 0;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_sessions' AND COLUMN_NAME = 'late_threshold_minutes') THEN
        ALTER TABLE attendance_sessions ADD COLUMN late_threshold_minutes INT NULL DEFAULT 0;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_sessions' AND COLUMN_NAME = 'allow_makeup') THEN
        ALTER TABLE attendance_sessions ADD COLUMN allow_makeup BIT(1) NULL DEFAULT b'1';
    END IF;
    UPDATE attendance_sessions SET check_in_mode = 'NORMAL' WHERE check_in_mode IS NULL;
    UPDATE attendance_sessions SET allow_early_minutes = 0 WHERE allow_early_minutes IS NULL;
    UPDATE attendance_sessions SET late_threshold_minutes = 0 WHERE late_threshold_minutes IS NULL;
    UPDATE attendance_sessions SET allow_makeup = b'1' WHERE allow_makeup IS NULL;

    -- ---------- attendance_records: 首次签到与更正分离 ----------
-- attendance_records 表：新增 first_check_in_at（首次真实签到时间）、updated_at/updated_by（最近更正信息）、manually_adjusted（是否人工调整）。
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'first_check_in_at') THEN
        ALTER TABLE attendance_records ADD COLUMN first_check_in_at DATETIME(6) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'updated_at') THEN
        ALTER TABLE attendance_records ADD COLUMN updated_at DATETIME(6) NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'updated_by') THEN
        ALTER TABLE attendance_records ADD COLUMN updated_by BIGINT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'manually_adjusted') THEN
        ALTER TABLE attendance_records ADD COLUMN manually_adjusted BIT(1) NULL DEFAULT b'0';
    END IF;
    -- 不批量回填 first_check_in_at：
    -- 旧数据由服务端在响应时仅对“未手工更正且状态为 PRESENT/LATE”的记录回退 attendance_time；
    -- 若教师首次手工更正旧记录，会先把旧 attendance_time 固化到 first_check_in_at，之后再更正/审批不可覆盖；
    -- 从未真实签到（ABSENT）的记录经手工/补签审批改为出勤时，first_check_in_at 保持为空，不把审批时间当首次签到。
    -- 注意：PENDING 仅为响应展示态，不加入数据库 ENUM，也不会写入数据库。

-- 状态列兼容：若原 status 为 ENUM 则扩充 LEAVE；若为 VARCHAR 则统一为 VARCHAR(20) 非空。
    -- 旧 MySQL 枚举扩充 LEAVE（若历史列为 VARCHAR 则改为 MODIFY COLUMN ... VARCHAR(20)）
    SET @status_type := (SELECT DATA_TYPE FROM information_schema.COLUMNS
                         WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'status');
    IF @status_type = 'enum' THEN
        ALTER TABLE attendance_records MODIFY COLUMN status ENUM('PRESENT','ABSENT','LATE','LEAVE') NOT NULL;
    ELSEIF @status_type IS NOT NULL THEN
        ALTER TABLE attendance_records MODIFY COLUMN status VARCHAR(20) NOT NULL;
    END IF;

    -- ---------- 新表：请假申请 ----------
-- 新表 leave_requests：学生请假单（类型、起止时间、原因、状态、审批意见/人/时间），外键关联班级与学生。
    CREATE TABLE IF NOT EXISTS leave_requests (
        id BIGINT NOT NULL AUTO_INCREMENT,
        classroom_id BIGINT NOT NULL,
        student_id BIGINT NOT NULL,
        leave_type VARCHAR(40) NOT NULL,
        start_at DATETIME(6) NOT NULL,
        end_at DATETIME(6) NOT NULL,
        reason VARCHAR(500) NOT NULL,
        status VARCHAR(20) NOT NULL,
        review_comment VARCHAR(500) NULL,
        reviewed_by BIGINT NULL,
        reviewed_at DATETIME(6) NULL,
        created_at DATETIME(6) NOT NULL,
        PRIMARY KEY (id),
        KEY idx_leave_class_student (classroom_id, student_id),
        CONSTRAINT fk_leave_classroom FOREIGN KEY (classroom_id) REFERENCES classrooms (id),
        CONSTRAINT fk_leave_student FOREIGN KEY (student_id) REFERENCES users (id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

    -- ---------- 新表：补签申诉 ----------
-- 新表 makeup_appeals：补签申诉单（关联场次与学生、原因、状态、原状态、目标状态、更正后状态、审批信息）。
    CREATE TABLE IF NOT EXISTS makeup_appeals (
        id BIGINT NOT NULL AUTO_INCREMENT,
        session_id BIGINT NOT NULL,
        student_id BIGINT NOT NULL,
        reason VARCHAR(500) NOT NULL,
        status VARCHAR(20) NOT NULL,
        original_status VARCHAR(20) NOT NULL,
        target_status VARCHAR(20) NULL,
        corrected_status VARCHAR(20) NULL,
        review_comment VARCHAR(500) NULL,
        reviewed_by BIGINT NULL,
        reviewed_at DATETIME(6) NULL,
        created_at DATETIME(6) NOT NULL,
        PRIMARY KEY (id),
        KEY idx_appeal_session_student (session_id, student_id),
        CONSTRAINT fk_appeal_session FOREIGN KEY (session_id) REFERENCES attendance_sessions (id),
        CONSTRAINT fk_appeal_student FOREIGN KEY (student_id) REFERENCES users (id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

    -- ---------- 新表：动态二维码令牌 ----------
-- 新表 session_qr_tokens：动态二维码令牌（session_id、唯一 token、过期时间），供教师端动态二维码轮换与学生扫码签到校验。
    CREATE TABLE IF NOT EXISTS session_qr_tokens (
        id BIGINT NOT NULL AUTO_INCREMENT,
        session_id BIGINT NOT NULL,
        token VARCHAR(80) NOT NULL,
        expires_at DATETIME(6) NOT NULL,
        created_at DATETIME(6) NOT NULL,
        PRIMARY KEY (id),
        UNIQUE KEY uk_qr_token (token),
        KEY idx_qr_session (session_id),
        CONSTRAINT fk_qr_session FOREIGN KEY (session_id) REFERENCES attendance_sessions (id)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
END $$

DELIMITER ;

CALL apply_attendance_v2();
DROP PROCEDURE IF EXISTS apply_attendance_v2;

-- 文件结尾：可选的验收核对查询（仅注释示例，不实际执行）。
-- 验收核对（可选）：
-- SELECT COLUMN_NAME, DATA_TYPE, COLUMN_TYPE FROM information_schema.COLUMNS
--  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records';
-- SELECT COLUMN_TYPE FROM information_schema.COLUMNS
--  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'attendance_records' AND COLUMN_NAME = 'status';
