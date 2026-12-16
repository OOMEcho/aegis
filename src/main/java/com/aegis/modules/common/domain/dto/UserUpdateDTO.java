package com.aegis.modules.common.domain.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import javax.validation.constraints.Email;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/**
 * 用户修改信息DTO
 *
 * @author xuesong.lei
 * @since 2025-09-14
 */
@Data
@ApiModel("用户修改信息DTO")
public class UserUpdateDTO {

    /**
     * 个人资料修改校验分组，与修改密码的校验规则分开
     */
    public interface Profile {
    }

    @ApiModelProperty("呢称")
    @NotBlank(groups = Profile.class, message = "昵称不能为空")
    @Size(groups = Profile.class, max = 32, message = "字段长度不能超过32个字符")
    private String nickname;

    @ApiModelProperty("版本号")
    @NotNull(groups = Profile.class, message = "请刷新后再编辑")
    private Integer version;

    @ApiModelProperty("邮箱")
    @NotBlank(groups = Profile.class, message = "邮箱不能为空")
    @Email(groups = Profile.class, message = "邮箱格式不正确")
    @Size(groups = Profile.class, max = 254, message = "字段长度不能超过254个字符")
    private String email;

    @ApiModelProperty("性别")
    private String sex;

    @ApiModelProperty("电话")
    @Size(groups = Profile.class, max = 20, message = "字段长度不能超过20个字符")
    private String phone;

    @ApiModelProperty("旧密码")
    @NotBlank(message = "旧密码不能为空")
    private String oldPassword;

    @ApiModelProperty("密码")
    @NotBlank(message = "密码不能为空")
    @Size(max = 1024, message = "密码密文长度超出限制")
    private String password;

    @ApiModelProperty("确认密码")
    @NotBlank(message = "确认密码不能为空")
    private String confirmPassword;
}
