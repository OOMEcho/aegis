package com.aegis.common.domain.dto;

import com.aegis.common.validator.EnumString;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 启停状态DTO
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
@Data
@Schema(description = "启停状态DTO")
public class StatusDTO {

    @Schema(description = "目标状态(0-启用,1-停用)")
    @NotBlank(message = "状态不能为空")
    @EnumString(value = {"0", "1"}, message = "状态参数错误")
    private String status;

    @Schema(description = "版本号")
    @NotNull(message = "请刷新后再操作")
    private Integer version;
}
