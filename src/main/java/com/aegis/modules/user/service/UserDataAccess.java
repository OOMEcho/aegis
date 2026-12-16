package com.aegis.modules.user.service;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.datascope.DataPermissionContext;
import com.aegis.common.exception.BusinessException;
import com.aegis.common.result.ResultCodeEnum;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户管理数据权限校验
 */
@Component
@RequiredArgsConstructor
public class UserDataAccess {

    // 复用角色管理的授权和撤销权限编码
    private static final String GRANT_ROLES = "system:role:selectAll";
    private static final String REVOKE_ROLES = "system:role:cancelAll";
    private static final String REVOKE_ROLE = "system:role:cancel";

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final DeptMapper deptMapper;
    private final PermissionMapper permissionMapper;

    /**
     * 构建用户查询的数据范围条件
     *
     * @param scope 当前用户的数据权限上下文
     * @return 可追加业务筛选条件的查询对象
     */
    public LambdaQueryWrapper<User> query(DataPermissionContext scope) {
        LambdaQueryWrapper<User> query = new LambdaQueryWrapper<>();
        if (scope.isAll()) {
            return query;
        }
        boolean hasDepartments = !scope.getDeptIds().isEmpty();
        boolean hasSelf = scope.isSelf();
        // 部门范围和本人范围满足其一即可，后续筛选条件作用于整个范围
        if (hasDepartments && hasSelf) {
            return query.and(group -> group.in(User::getDeptId, scope.getDeptIds())
                    .or().eq(User::getId, scope.getUserId()));
        }
        if (hasDepartments) {
            return query.in(User::getDeptId, scope.getDeptIds());
        }
        if (hasSelf) {
            return query.eq(User::getId, scope.getUserId());
        }
        // 没有可访问范围时返回空结果
        return query.apply("1 = 0");
    }

    /**
     * 校验目标用户是否允许操作，并在写入事务内锁定记录
     *
     * @param id 目标用户ID
     * @param scope 当前用户的数据权限上下文
     * @return 已锁定的目标用户
     */
    public User getForUpdate(Long id, DataPermissionContext scope) {
        // 保留超级管理员和当前用户的操作保护
        if (CommonConstants.SUPER_ADMIN_ID.equals(id)) {
            throw new BusinessException("超级管理员不允许操作");
        }
        if (scope.getUserId().equals(id)) {
            throw new BusinessException("当前用户不允许操作");
        }
        User user = userMapper.selectOne(query(scope).eq(User::getId, id).last("FOR UPDATE"));
        if (user == null) {
            throw new BusinessException("用户不存在或不在可管理范围内");
        }
        return user;
    }

    /**
     * 敏感操作还要求操作者能够覆盖目标账号的当前权限
     */
    public void checkSensitiveTarget(User target, DataPermissionContext scope) {
        if (CommonConstants.SUPER_ADMIN_ID.equals(scope.getUserId())) {
            return;
        }
        List<String> targetPermissions = permissionMapper.selectPermCodesByUserId(target.getId());
        if (targetPermissions.isEmpty()) {
            return;
        }
        Set<String> operatorPermissions = new HashSet<>(permissionMapper.selectPermCodesByUserId(scope.getUserId()));
        if (!operatorPermissions.containsAll(targetPermissions)) {
            throw new BusinessException("无权对该账号执行敏感操作");
        }
    }

    /**
     * 校验新增用户或调部门时的目标部门
     *
     * @param deptId 目标部门ID
     * @param scope 当前用户的数据权限上下文
     */
    public void checkDepartment(Long deptId, DataPermissionContext scope) {
        if (!scope.allowsDepartment(deptId)) {
            throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
        }
        if (deptId != null && deptMapper.selectById(deptId) == null) {
            throw new BusinessException("部门不存在");
        }
    }

    /**
     * 校验角色变更所需的权限和可操作角色范围
     *
     * @param scope 当前用户的数据权限上下文
     * @param added 本次新增的角色ID集合
     * @param removed 本次撤销的角色ID集合
     */
    public void checkRoleChanges(DataPermissionContext scope, Set<Long> added, Set<Long> removed) {
        if (added.isEmpty() && removed.isEmpty()) {
            return;
        }
        // 从数据库读取当前有效权限，避免使用登录时缓存的角色操作权限
        List<String> permissions = permissionMapper.selectPermCodesByUserId(scope.getUserId());
        if ((!added.isEmpty() && !permissions.contains(GRANT_ROLES))
                || (!removed.isEmpty() && lacksRevokePermission(permissions))) {
            throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
        }
        if (!added.isEmpty()) {
            checkRoleAccess(scope, added, true);
        }
        if (!removed.isEmpty()) {
            checkRoleAccess(scope, removed, false);
        }
    }

    /**
     * 校验操作者能否处理本次变更涉及的角色
     *
     * @param scope 当前用户的数据权限上下文
     * @param ids 待变更的角色ID集合
     * @param granting 是否为授予角色
     */
    private void checkRoleAccess(DataPermissionContext scope, Set<Long> ids, boolean granting) {

        boolean superAdmin = CommonConstants.SUPER_ADMIN_ID.equals(scope.getUserId());
        Collection<Role> roles;
        if (superAdmin) {
            roles = roleMapper.selectByIds(ids).stream()
                    .filter(role -> !granting || CommonConstants.NORMAL_STATUS.equals(role.getStatus()))
                    .collect(Collectors.toList());
        } else {
            // 其他操作者只能处理自己持有的启用角色，超级管理员角色除外
            roles = manageableRoles(scope);
        }
        Set<Long> allowed = roles.stream().map(Role::getId).collect(Collectors.toSet());
        if (!allowed.containsAll(ids)) {
            throw new BusinessException(ResultCodeEnum.LACK_OF_AUTHORITY);
        }
    }

    /**
     * 判断当前用户是否缺少角色撤销权限
     *
     * @param permissions 权限编码列表
     * @return 是否同时缺少单个和批量撤销权限
     */
    private boolean lacksRevokePermission(List<String> permissions) {
        return !permissions.contains(REVOKE_ROLES) && !permissions.contains(REVOKE_ROLE);
    }

    /**
     * 查询已绑定角色中当前用户可撤销的角色，不依赖角色授予权限
     *
     * @param scope 当前用户的数据权限上下文
     * @param bound 已绑定的角色列表
     * @return 可撤销的角色ID列表
     */
    public List<Long> revocableRoleIds(DataPermissionContext scope, List<Role> bound) {
        if (bound.isEmpty() || lacksRevokePermission(permissionMapper.selectPermCodesByUserId(scope.getUserId()))) {
            return Collections.emptyList();
        }
        if (CommonConstants.SUPER_ADMIN_ID.equals(scope.getUserId())) {
            return bound.stream().map(Role::getId).collect(Collectors.toList());
        }
        Set<Long> allowed = manageableRoles(scope).stream().map(Role::getId).collect(Collectors.toSet());
        return bound.stream().map(Role::getId).filter(allowed::contains).collect(Collectors.toList());
    }

    /**
     * 查询普通用户可管理的启用角色，排除超级管理员角色
     *
     * @param scope 当前用户的数据权限上下文
     * @return 可管理的角色列表
     */
    private List<Role> manageableRoles(DataPermissionContext scope) {
        return roleMapper.getEnabledUserRoles(scope.getUserId()).stream()
                .filter(role -> !CommonConstants.ADMIN_ROLE.equals(role.getRoleCode()))
                .collect(Collectors.toList());
    }

    /**
     * 按当前用户的授予权限和可管理角色限制候选范围
     *
     * @param query 角色查询条件
     * @param scope 当前用户的数据权限上下文
     */
    public void restrictAssignableRoles(LambdaQueryWrapper<Role> query, DataPermissionContext scope) {
        query.eq(Role::getStatus, CommonConstants.NORMAL_STATUS);
        if (!permissionMapper.selectPermCodesByUserId(scope.getUserId()).contains(GRANT_ROLES)) {
            query.apply("1 = 0");
        } else if (!CommonConstants.SUPER_ADMIN_ID.equals(scope.getUserId())) {
            List<Long> ids = manageableRoles(scope).stream().map(Role::getId).collect(Collectors.toList());
            if (ids.isEmpty()) {
                query.apply("1 = 0");
            } else {
                query.in(Role::getId, ids);
            }
        }
    }
}
