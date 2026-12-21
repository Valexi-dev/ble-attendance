// 文件作用：注册请求 DTO（邮箱、密码、角色），带格式校验与严格角色反序列化。
// 关联入口：AuthController POST api/auth/register；UserService.register 检查邮箱是否已存在并创建用户；对应前端 Network.kt 的 RegisterRequest。
// 【答辩定位：注册】
package com.example.ble_attendance_backend.dto;

import com.example.ble_attendance_backend.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

// 字段约束：email 非空/格式/长度<=254/域名后缀；password 非空白且 8~120 位；role 必填且经 StrictRoleDeserializer 严格解析。
public record RegisterRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be valid")
        @Size(max = 254, message = "email must be at most 254 characters")
        @Pattern(regexp = "^[^\\s@]+@([^\\s@.]+\\.)+[^\\s@.]{2,}$",
                message = "email must have a domain suffix such as .com or .cn")
        String email,
        @NotBlank(message = "password is required")
        @Size(min = 8, max = 120, message = "password must be between 8 and 120 characters")
        String password,
        @NotNull(message = "role is required")
        @JsonDeserialize(using = RegisterRequest.StrictRoleDeserializer.class)
        Role role) {

    /** 邮箱两端空格在进入校验和持久化前去掉，密码保持原样。 */
    public RegisterRequest {
        email = email == null ? null : email.trim();
    }

    /**
     * 角色只接受字符串 TEACHER / STUDENT。
     *
     * <p>Jackson 3 默认会把 JSON 数字按枚举序号转换（例如 0 -> TEACHER），
     * 也会把数字字符串等其它取值当成非法枚举，这里统一在反序列化阶段拒绝，
     * 由 AuthController 把 HttpMessageNotReadableException 转成 400，避免写入脏数据。</p>
     */
    public static final class StrictRoleDeserializer extends ValueDeserializer<Role> {
        @Override
// deserialize：只接受 JSON 字符串 "TEACHER" 或 "STUDENT"（区分大小写）；数字、其他字符串或 null 等一律报输入不匹配。
        public Role deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
            if (parser.currentToken() != JsonToken.VALUE_STRING) {
                return context.reportInputMismatch(Role.class, "role must be one of TEACHER, STUDENT");
            }
            String text = parser.getString();
            if ("TEACHER".equals(text)) {
                return Role.TEACHER;
            }
            if ("STUDENT".equals(text)) {
                return Role.STUDENT;
            }
            return context.reportInputMismatch(Role.class, "role must be one of TEACHER, STUDENT");
        }
    }
}
