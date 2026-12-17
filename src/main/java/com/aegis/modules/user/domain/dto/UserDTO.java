package com.aegis.modules.user.domain.dto;

import com.aegis.common.domain.dto.PageDTO;
import com.aegis.common.validator.ValidGroup;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;

/**
 * 用户DTO
 *
 * @author xuesong.lei
 * @since 2025-09-14
 */
@Data
@Schema(description = "用户DTO")
@EqualsAndHashCode(callSuper = true)
public class UserDTO extends PageDTO {

    @Schema(description = "主键ID")
    @Null(groups = ValidGroup.Create.class, message = "应用ID必须为空")
    @NotNull(groups = ValidGroup.Update.class, message = "应用ID不能为空")
    private Long id;

    @Schema(description = "版本号")
    @NotNull(groups = ValidGroup.Update.class, message = "请刷新后再编辑")
    private Integer version;

    @Schema(description = "部门ID")
    @NotNull(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, message = "请选择部门")
    private Long deptId;

    @Schema(description = "用户名")
    @NotBlank(groups = ValidGroup.Create.class, message = "用户名不能为空")
    @Size(groups = ValidGroup.Create.class, min = 6, max = 20, message = "用户名长度必须在6到20个字符之间")
    private String username;

    @Schema(description = "呢称")
    @NotBlank(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, message = "昵称不能为空")
    @Size(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, max = 32, message = "字段长度不能超过32个字符")
    private String nickname;

    @Schema(description = "邮箱")
    @NotBlank(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, message = "邮箱不能为空")
    @Email(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, message = "邮箱格式不正确")
    @Size(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, max = 254, message = "字段长度不能超过254个字符")
    private String email;

    @Schema(description = "性别")
    private String sex;

    @Schema(description = "电话")
    @Size(groups = {ValidGroup.Create.class, ValidGroup.Update.class}, max = 20, message = "字段长度不能超过20个字符")
    private String phone;

    @Schema(description = "状态")
    private String status;

    @Schema(description = "开始时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate beginTime;

    @Schema(description = "结束时间")
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endTime;

    @Schema(description = "角色列表")
    private List<Long> roleIds;
}
