package com.aegis.common.datascope;

import java.util.Collections;
import com.aegis.common.constant.CommonConstants;
import com.aegis.common.exception.BusinessException;
import com.aegis.common.result.ResultCodeEnum;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static com.aegis.common.constant.DataScopeConstants.*;

/**
 * 数据权限处理器
 *
 * @author xuesong.lei
 * @since 2025-09-10
 */
@Component
@RequiredArgsConstructor
public class DataPermissionHandler {

    private final DeptMapper deptMapper;

    private final RoleMapper roleMapper;

    /**
     * 根据当前用户和启用角色计算数据权限范围
     *
     * @return 当前用户的数据权限上下文
     */
    public DataPermissionContext getCurrentUserDataPermission() {
        User user = SecurityUtils.getCurrentUser();
        if (!CommonConstants.NORMAL_STATUS.equals(user.getStatus())) {
            throw new BusinessException(ResultCodeEnum.USER_IS_DISABLE);
        }

        DataPermissionContext context = new DataPermissionContext();
        context.setUserId(user.getId());
        List<Role> roles = roleMapper.getEnabledUserRoles(user.getId());
        Set<String> scopes = roles.stream().map(Role::getDataScope).collect(Collectors.toSet());
        // 超级管理员或任一启用角色拥有全部数据权限时，无需再计算部门范围
        if (CommonConstants.SUPER_ADMIN_ID.equals(user.getId()) || scopes.contains(DATA_SCOPE_ALL)) {
            context.setAll(true);
            return context;
        }
        context.setSelf(scopes.contains(DATA_SCOPE_SELF));

        // 合并自定义部门、本部门及下级部门等角色授权范围
        Set<Long> departments = new HashSet<>();
        if (scopes.contains(DATA_SCOPE_CUSTOM)) {
            departments.addAll(roleMapper.getCustomDeptIds(user.getId()));
        }
        if (user.getDeptId() != null) {
            if (scopes.contains(DATA_SCOPE_DEPT)) {
                departments.add(user.getDeptId());
            }
            if (scopes.contains(DATA_SCOPE_DEPT_AND_CHILD)) {
                departments.addAll(deptMapper.getDeptAndChildrenIds(user.getDeptId()));
            }
        }
        context.setDeptIds(Collections.unmodifiableSet(departments));
        return context;
    }
}
