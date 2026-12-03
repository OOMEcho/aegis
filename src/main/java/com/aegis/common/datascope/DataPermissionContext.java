package com.aegis.common.datascope;

import java.util.Collections;
import lombok.Data;

import java.util.Set;

/**
 * 数据权限上下文
 *
 * @author xuesong.lei
 * @since 2025-09-10
 */
@Data
public class DataPermissionContext {

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 是否拥有全部数据权限
     */
    private boolean all;
    /**
     * 是否可以访问归属于当前用户的数据
     */
    private boolean self;
    /**
     * 所有启用角色授权的部门ID集合
     */
    private Set<Long> deptIds = Collections.emptySet();

    /**
     * 判断目标部门是否在授权范围内
     *
     * @param deptId 目标部门ID，为空表示未分配部门
     * @return 是否允许操作目标部门
     */
    public boolean allowsDepartment(Long deptId) {
        return all || (deptId != null && deptIds.contains(deptId));
    }
}
