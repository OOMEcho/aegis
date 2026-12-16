package com.aegis.modules.role.service.impl;

import java.util.Collections;
import com.aegis.common.constant.CommonConstants;
import com.aegis.common.datascope.DataPermissionContext;
import com.aegis.common.datascope.DataPermissionHandler;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.dept.domain.dto.DeptDTO;
import com.aegis.modules.dept.service.DeptService;
import com.aegis.modules.role.domain.dto.*;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.role.domain.entity.RoleDept;
import com.aegis.modules.role.domain.entity.RolePermission;
import com.aegis.modules.role.domain.vo.RoleVO;
import com.aegis.modules.role.domain.vo.RoleWithDeptVO;
import com.aegis.modules.role.mapper.RoleDeptMapper;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.role.mapper.RolePermissionMapper;
import com.aegis.modules.role.service.RoleConvert;
import com.aegis.modules.role.service.RoleService;
import com.aegis.modules.user.domain.entity.UserRole;
import com.aegis.modules.user.domain.vo.UserVO;
import com.aegis.modules.user.mapper.UserRoleMapper;
import com.aegis.modules.user.service.UserDataAccess;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-10
 */
@Service
@RequiredArgsConstructor
public class RoleServiceImpl implements RoleService {

    private final RoleMapper roleMapper;

    private final RoleDeptMapper roleDeptMapper;

    private final RolePermissionMapper rolePermissionMapper;

    private final UserRoleMapper userRoleMapper;

    private final RoleConvert roleConvert;

    private final DeptService deptService;

    private final DataPermissionHandler dataPermissionHandler;

    private final UserDataAccess userDataAccess;

    @Override
    public PageVO<RoleVO> pageList(RoleDTO dto) {
        LambdaQueryWrapper<Role> queryWrapper = new LambdaQueryWrapper<>();

        queryWrapper.like(StringUtils.isNotBlank(dto.getRoleName()), Role::getRoleName, dto.getRoleName())
                .like(StringUtils.isNotBlank(dto.getRoleCode()), Role::getRoleCode, dto.getRoleCode())
                .eq(StringUtils.isNotBlank(dto.getStatus()), Role::getStatus, dto.getStatus())
                .orderByAsc(Role::getOrderNum, Role::getId);
        if (dto.isAssignableOnly()) {
            userDataAccess.restrictAssignableRoles(queryWrapper, dataPermissionHandler.getCurrentUserDataPermission());
        }

        return PageUtils.of(dto).pagingAndConvert(roleMapper, queryWrapper, roleConvert::toRoleVo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String updateStatus(Long id) {
        Role role = roleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException("角色不存在或已删除");
        }
        // 不能操作超级管理员角色
        checkIsAdminRole(role.getRoleCode());

        if (CommonConstants.NORMAL_STATUS.equals(role.getStatus())) {
            role.setStatus(CommonConstants.DISABLE_STATUS);
        } else {
            role.setStatus(CommonConstants.NORMAL_STATUS);
        }

        if (roleMapper.updateById(role) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }
        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String delete(Long id) {
        Role role = roleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException("角色不存在或已删除");
        }
        // 不能操作超级管理员角色
        checkIsAdminRole(role.getRoleCode());

        LambdaQueryWrapper<UserRole> userRoleWrapper = new LambdaQueryWrapper<>();
        userRoleWrapper.eq(UserRole::getRoleId, id);
        if (userRoleMapper.selectCount(userRoleWrapper) > 0) {
            throw new BusinessException(String.format("%1$s已分配，不能删除", role.getRoleName()));
        }

        // 删除角色与权限关联
        rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, id));

        // 删除角色与部门关联
        roleDeptMapper.delete(new LambdaQueryWrapper<RoleDept>().eq(RoleDept::getRoleId, id));

        if (roleMapper.deleteById(id) != 1) {
            throw new BusinessException("角色不存在或已删除");
        }
        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(RoleDTO dto) {
        Role role = roleConvert.toRole(dto);

        // 检查角色名称是否存在
        checkSameRoleName(role);

        // 检查角色编码是否存在
        checkSameRoleCode(role);

        role.setCreateBy(SecurityUtils.getUserId());

        roleMapper.insert(role);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(RoleDTO dto) {
        Role role = roleConvert.toRole(dto);

        // 不能操作超级管理员角色
        Role existingRole = roleMapper.selectById(role.getId());
        if (existingRole == null) {
            throw new BusinessException("角色不存在");
        }
        checkIsAdminRole(existingRole.getRoleCode());

        // 状态和数据范围统一由各自的授权入口维护
        role.setStatus(null);
        role.setDataScope(null);
        role.setDeptCheckStrictly(null);

        // 检查角色名称是否存在
        checkSameRoleName(role);

        // 检查角色编码是否存在
        checkSameRoleCode(role);

        role.setUpdateBy(SecurityUtils.getUserId());

        if (roleMapper.updateById(role) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String updateRoleDataScope(RoleDataScopeDTO dto) {
        // 不能操作超级管理员角色
        Role existingRole = roleMapper.selectById(dto.getId());
        if (existingRole == null) {
            throw new BusinessException("角色不存在");
        }
        checkIsAdminRole(existingRole.getRoleCode());

        Role updateRole = new Role();
        updateRole.setId(dto.getId());
        updateRole.setUpdateBy(SecurityUtils.getUserId());
        updateRole.setDeptCheckStrictly(dto.getDeptCheckStrictly());
        updateRole.setDataScope(dto.getDataScope());

        updateRole.setVersion(dto.getVersion());
        if (roleMapper.updateById(updateRole) != 1) {
            throw new BusinessException("角色已更新，请刷新后重试");
        }

        // 先删除角色与部门关联
        roleDeptMapper.delete(new LambdaQueryWrapper<RoleDept>().eq(RoleDept::getRoleId, dto.getId()));

        // 再新增角色与部门关联
        List<RoleDept> roleDeptList = new ArrayList<>();
        if (dto.getDeptIds() != null) {
            for (Long deptId : dto.getDeptIds()) {
                RoleDept roleDept = new RoleDept();
                roleDept.setRoleId(dto.getId());
                roleDept.setDeptId(deptId);
                roleDeptList.add(roleDept);
            }
        }
        if (!roleDeptList.isEmpty()) {
            roleDeptMapper.insert(roleDeptList);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    public PageVO<UserVO> allocatedList(UserAndRoleQueryDTO dto) {
        return PageUtils.of(dto).paging(roleMapper.allocatedList(dto, dataPermissionHandler.getCurrentUserDataPermission()));
    }

    @Override
    public PageVO<UserVO> unallocatedList(UserAndRoleQueryDTO dto) {
        return PageUtils.of(dto).paging(roleMapper.unallocatedList(dto, dataPermissionHandler.getCurrentUserDataPermission()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String cancel(CancelDTO dto) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        userDataAccess.checkRoleChanges(scope, Collections.emptySet(), Collections.singleton(dto.getRoleId()));
        userDataAccess.getForUpdate(dto.getUserId(), scope);
        userRoleMapper.delete(new LambdaQueryWrapper<UserRole>()
                .eq(UserRole::getRoleId, dto.getRoleId())
                .eq(UserRole::getUserId, dto.getUserId()));

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String cancelAll(CancelAllDTO dto) {
        if (dto.getUserIds().isEmpty()) {
            return CommonConstants.SUCCESS_MESSAGE;
        }
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        userDataAccess.checkRoleChanges(scope, Collections.emptySet(), Collections.singleton(dto.getRoleId()));
        lockUsers(dto.getUserIds(), scope);
        userRoleMapper.delete(new LambdaQueryWrapper<UserRole>()
                .eq(UserRole::getRoleId, dto.getRoleId())
                .in(UserRole::getUserId, dto.getUserIds()));

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String selectAll(CancelAllDTO dto) {
        if (dto.getUserIds().isEmpty()) {
            return CommonConstants.SUCCESS_MESSAGE;
        }
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        userDataAccess.checkRoleChanges(scope, Collections.singleton(dto.getRoleId()), Collections.emptySet());
        lockUsers(dto.getUserIds(), scope);
        List<UserRole> userRoleList = new ArrayList<>();
        // 跳过已分配的用户，重复提交时避免插入重复的角色关联
        Set<Long> assigned = userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>()
                        .eq(UserRole::getRoleId, dto.getRoleId()).in(UserRole::getUserId, dto.getUserIds())
                        .last("FOR UPDATE"))
                .stream().map(UserRole::getUserId).collect(Collectors.toSet());
        for (Long userId : dto.getUserIds().stream().distinct().collect(Collectors.toList())) {
            if (assigned.contains(userId)) {
                continue;
            }
            UserRole userRole = new UserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(dto.getRoleId());
            userRoleList.add(userRole);
        }
        if (!userRoleList.isEmpty()) {
            userRoleMapper.insert(userRoleList);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    /**
     * 按用户ID顺序校验并锁定批量授权或撤销的目标用户
     *
     * @param userIds 目标用户ID列表
     * @param scope 当前用户的数据权限上下文
     */
    private void lockUsers(List<Long> userIds, DataPermissionContext scope) {
        userIds.stream().distinct().sorted().forEach(id -> userDataAccess.getForUpdate(id, scope));
    }

    @Override
    @Transactional(readOnly = true)
    public RoleWithDeptVO roleWithDeptTree(Long roleId) {
        final Role role = roleMapper.selectById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        RoleWithDeptVO roleWithDeptVO = new RoleWithDeptVO();
        roleWithDeptVO.setVersion(role.getVersion());
        roleWithDeptVO.setDataScope(role.getDataScope());
        roleWithDeptVO.setDeptCheckStrictly(role.getDeptCheckStrictly());
        roleWithDeptVO.setCheckedKeys(roleDeptMapper.selectDeptListByRoleId(roleId, role.getDeptCheckStrictly()));
        roleWithDeptVO.setTrees(deptService.tree(new DeptDTO()));

        return roleWithDeptVO;
    }

    private void checkIsAdminRole(String roleCode) {
        if (CommonConstants.ADMIN_ROLE.equals(roleCode)) {
            throw new BusinessException("不允许操作超级管理员角色");
        }
    }

    private void checkSameRoleCode(Role role) {
        LambdaQueryWrapper<Role> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Role::getRoleCode, role.getRoleCode())
                .ne(ObjectUtils.isNotEmpty(role.getId()), Role::getId, role.getId());
        if (roleMapper.selectCount(queryWrapper) > 0) {
            throw new BusinessException("角色编码已存在");
        }
    }

    private void checkSameRoleName(Role role) {
        LambdaQueryWrapper<Role> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Role::getRoleName, role.getRoleName())
                .ne(ObjectUtils.isNotEmpty(role.getId()), Role::getId, role.getId());
        if (roleMapper.selectCount(queryWrapper) > 0) {
            throw new BusinessException("角色名称已存在");
        }
    }

    @Override
    public List<String> getRolePermissions(Long roleId) {
        LambdaQueryWrapper<RolePermission> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(RolePermission::getRoleId, roleId);
        List<RolePermission> rolePermissions = rolePermissionMapper.selectList(queryWrapper);
        List<String> permCodes = new ArrayList<>();
        for (RolePermission rp : rolePermissions) {
            permCodes.add(rp.getPermCode());
        }
        return permCodes;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String assignPermissions(Long roleId, List<String> permCodes) {
        // 不能操作超级管理员角色
        Role role = roleMapper.selectById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }
        checkIsAdminRole(role.getRoleCode());

        // 先删除角色原有权限
        rolePermissionMapper.delete(new LambdaQueryWrapper<RolePermission>().eq(RolePermission::getRoleId, roleId));

        // 再新增角色权限关联
        if (permCodes != null && !permCodes.isEmpty()) {
            List<RolePermission> rolePermissionList = new ArrayList<>();
            for (String permCode : permCodes) {
                RolePermission rp = new RolePermission();
                rp.setRoleId(roleId);
                rp.setPermCode(permCode);
                rolePermissionList.add(rp);
            }
            rolePermissionMapper.insert(rolePermissionList);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }
}
