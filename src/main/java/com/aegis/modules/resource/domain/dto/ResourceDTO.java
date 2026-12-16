package com.aegis.modules.resource.domain.dto;

import com.aegis.common.domain.dto.PageDTO;
import com.aegis.common.validator.ValidGroup;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import lombok.EqualsAndHashCode;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;

/**
 * 资源DTO
 *
 * @author xuesong.lei
 * @since 2026-01-12
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ApiModel("资源DTO")
public class ResourceDTO extends PageDTO {

    @ApiModelProperty("主键ID")
    @NotNull(message = "ID不能为空", groups = {ValidGroup.Update.class})
    private Long id;

    @ApiModelProperty("版本号")
    @NotNull(groups = ValidGroup.Update.class, message = "请刷新后再编辑")
    private Integer version;

    @ApiModelProperty("请求方法(GET/POST/PUT/DELETE/ALL)")
    @NotBlank(message = "请求方法不能为空", groups = {ValidGroup.Create.class, ValidGroup.Update.class})
    private String requestMethod;

    @ApiModelProperty("URI匹配模式(Ant风格)")
    @NotBlank(message = "URI不能为空", groups = {ValidGroup.Create.class, ValidGroup.Update.class})
    private String requestUri;

    @ApiModelProperty("关联权限编码")
    @NotBlank(message = "权限编码不能为空", groups = {ValidGroup.Create.class, ValidGroup.Update.class})
    private String permCode;

    @ApiModelProperty("状态(0-正常,1-停用)")
    private String status;

    @ApiModelProperty("备注")
    private String remark;
}
