package com.aegis.modules.common.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 用户修改信息DTO
 *
 * @author xuesong.lei
 * @since 2025-09-14
 */
@Data
@Schema(description = "用户修改信息DTO")
public class UserUpdateDTO {

    /**
     * 个人资料修改校验分组，与修改密码的校验规则分开
     */
    public interface Profile {
    }

    @Schema(description = "呢称")
    @NotBlank(groups = Profile.class, message = "昵称不能为空")
    @Size(groups = Profile.class, max = 32, message = "字段长度不能超过32个字符")
    private String nickname;

    @Schema(description = "版本号")
    @NotNull(groups = Profile.class, message = "请刷新后再编辑")
    private Integer version;

    @Schema(description = "邮箱")
    @NotBlank(groups = Profile.class, message = "邮箱不能为空")
    @Email(groups = Profile.class, message = "邮箱格式不正确")
    @Size(groups = Profile.class, max = 254, message = "字段长度不能超过254个字符")
    private String email;

    @Schema(description = "性别")
    private String sex;

    @Schema(description = "电话")
    @Size(groups = Profile.class, max = 20, message = "字段长度不能超过20个字符")
    private String phone;

    @Schema(description = "旧密码")
    @NotBlank(message = "旧密码不能为空")
    private String oldPassword;

    @Schema(description = "密码")
    @NotBlank(message = "密码不能为空")
    @Size(max = 1024, message = "密码密文长度超出限制")
    private String password;

    @Schema(description = "确认密码")
    @NotBlank(message = "确认密码不能为空")
    private String confirmPassword;
}
