package com.aegis.modules.role.domain.vo;

import com.aegis.common.domain.vo.TreeVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 角色对应的菜单树或部门树
 *
 * @author xuesong.lei
 * @since 2025-09-13
 */
@Data
@Schema(description = "角色对应的菜单树或部门树")
public class RoleWithDeptVO {

    @Schema(description = "版本号")
    private Integer version;

    @Schema(description = "数据范围(1-全部数据权限,2-自定数据权限,3-本部门数据权限,4-本部门及以下数据权限,5-仅本人数据权限)")
    private String dataScope;

    @Schema(description = "部门树选择项是否关联显示")
    private Integer deptCheckStrictly;

    @Schema(description = "被选中的节点")
    private List<Long> checkedKeys;

    @Schema(description = "树形结构")
    private List<TreeVO> trees;
}
