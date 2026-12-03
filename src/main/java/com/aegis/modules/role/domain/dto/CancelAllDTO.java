package com.aegis.modules.role.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 批量选择角色授权用户DTO
 *
 * @author xuesong.lei
 * @since 2025-09-13
 */
@Data
@Schema(description = "批量选择角色授权用户DTO")
public class CancelAllDTO {

    @NotNull(message = "角色ID不能为空")
    @Schema(description = "角色ID")
    private Long roleId;

    @NotNull(message = "用户组ID不能为空")
    @Schema(description = "用户组ID")
    private List<@NotNull(message = "用户ID不能为空") Long> userIds;
}
