package com.aegis.modules.user.service.impl;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.datascope.DataPermissionContext;
import com.aegis.common.datascope.DataPermissionHandler;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.config.security.customize.TokenService;
import com.aegis.modules.dept.domain.entity.Dept;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.user.domain.dto.UserDTO;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.domain.entity.UserRole;
import com.aegis.modules.user.domain.vo.UserVO;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.modules.user.mapper.UserRoleMapper;
import com.aegis.modules.user.service.UserConvert;
import com.aegis.modules.user.service.UserDataAccess;
import com.aegis.modules.user.service.UserService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-04
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserMapper userMapper;

    private final DeptMapper deptMapper;

    private final UserRoleMapper userRoleMapper;

    private final UserConvert userConvert;

    private final TokenService tokenService;

    private final DataPermissionHandler dataPermissionHandler;

    private final UserDataAccess userDataAccess;

    @Override
    public PageVO<UserVO> pageList(UserDTO dto) {
        // 先限制当前用户的可见范围，再追加页面筛选条件，分页总数使用同一范围
        LambdaQueryWrapper<User> queryWrapper = userDataAccess.query(dataPermissionHandler.getCurrentUserDataPermission());

        queryWrapper.like(StringUtils.isNotBlank(dto.getNickname()), User::getNickname, dto.getNickname())
                .like(StringUtils.isNotBlank(dto.getUsername()), User::getUsername, dto.getUsername())
                .like(StringUtils.isNotBlank(dto.getEmail()), User::getEmail, dto.getEmail())
                .like(StringUtils.isNotBlank(dto.getPhone()), User::getPhone, dto.getPhone())
                .eq(StringUtils.isNotBlank(dto.getStatus()), User::getStatus, dto.getStatus())
                .and(ObjectUtils.isNotNull(dto.getDeptId()), w -> w
                        .eq(User::getDeptId, dto.getDeptId())
                        .or()
                        .apply("dept_id IN (SELECT id FROM t_dept WHERE FIND_IN_SET({0}, ancestors))", dto.getDeptId())
                )
                .ge(dto.getBeginTime() != null, User::getCreateTime, dto.getBeginTime())
                .lt(dto.getEndTime() != null, User::getCreateTime,
                        dto.getEndTime() == null ? null : dto.getEndTime().plusDays(1));

        PageVO<UserVO> pageResult = PageUtils.of(dto).pagingAndConvert(userMapper, queryWrapper, userConvert::toUserVo);
        setOnlineStatus(pageResult.getRecords());
        setDeptInfo(pageResult.getRecords());
        setRoleInfo(pageResult.getRecords());
        return pageResult;
    }

    @Override
    public UserVO detail(Long id) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        User user = userMapper.selectOne(userDataAccess.query(scope)
                .eq(User::getId, id));
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        UserVO userVo = userConvert.toUserVo(user);
        userVo.setRoleList(userRoleMapper.selectBoundRoles(userVo.getId()));
        userVo.setRevocableRoleIds(userDataAccess.revocableRoleIds(scope, userVo.getRoleList()));
        if (user.getDeptId() != null) {
            userVo.setDept(deptMapper.selectById(user.getDeptId()));
        }
        return userVo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String updateStatus(Long id, String status, Integer version) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        User user = userDataAccess.getForUpdate(id, scope);
        userDataAccess.checkSensitiveTarget(user, scope);
        if (!Objects.equals(version, user.getVersion())) {
            throw new BusinessException("数据已更新，请刷新后重试");
        }
        if (status.equals(user.getStatus())) {
            return CommonConstants.SUCCESS_MESSAGE;
        }
        user.setStatus(status);
        if (userMapper.updateById(user) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }
        if (CommonConstants.DISABLE_STATUS.equals(user.getStatus())) {
            tokenService.invalidateSessionAfterCommit(user.getUsername());
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String delete(Long id) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        User user = userDataAccess.getForUpdate(id, scope);
        userDataAccess.checkSensitiveTarget(user, scope);

        userRoleMapper.delete(new LambdaQueryWrapper<UserRole>().eq(UserRole::getUserId, id));

        if (userMapper.retireUser(id, scope.getUserId()) != 1) {
            throw new BusinessException("用户不存在或已删除");
        }
        tokenService.invalidateSessionAfterCommit(user.getUsername());

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(UserDTO dto) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        userDataAccess.checkDepartment(dto.getDeptId(), scope);
        Set<Long> roleIds = requestedRoles(dto.getRoleIds());
        userDataAccess.checkRoleChanges(scope, roleIds, Collections.emptySet());

        if (userMapper.countByUsernameIncludingDeleted(dto.getUsername()) > 0) {
            throw new BusinessException("用户名已被占用，已删除账号的用户名不能复用");
        }
        userMapper.checkContacts(null, dto.getEmail(), dto.getPhone());
        User user = userConvert.toUser(dto);
        if (StringUtils.isBlank(user.getPhone())) {
            user.setPhone(null);
        }
        user.setPassword(SecurityUtils.encryptPassword(CommonConstants.DEFAULT_PASSWORD));
        user.setCreateBy(SecurityUtils.getUserId());
        userMapper.insert(user);

        insertUserRole(user.getId(), roleIds);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(UserDTO dto) {
        // 编辑资料时保留用户名及状态，启停由独立接口处理
        dto.setUsername(null);
        dto.setStatus(null);

        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        // 校验并锁定目标用户，调部门时还要校验新部门
        User existing = userDataAccess.getForUpdate(dto.getId(), scope);
        if (dto.getDeptId() != null && !Objects.equals(dto.getDeptId(), existing.getDeptId())) {
            userDataAccess.checkDepartment(dto.getDeptId(), scope);
        }

        // 变更登录联系方式时，检查操作者能否管理目标账号的当前权限
        if ((dto.getPhone() != null && !Objects.equals(dto.getPhone(), existing.getPhone()))
                || (dto.getEmail() != null && !Objects.equals(dto.getEmail(), existing.getEmail()))) {
            userDataAccess.checkSensitiveTarget(existing, scope);
        }

        User user = userConvert.toUser(dto);

        userMapper.checkContacts(dto.getId(), dto.getEmail(), dto.getPhone());
        user.setUpdateBy(SecurityUtils.getUserId());
        userMapper.updateProfileFields(user);

        // 未传角色列表时保留原角色，显式传空列表时撤销现有角色
        if (dto.getRoleIds() != null) {
            updateUserRoles(dto.getId(), requestedRoles(dto.getRoleIds()), scope);
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String resetPassword(Long id) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        User existing = userDataAccess.getForUpdate(id, scope);
        userDataAccess.checkSensitiveTarget(existing, scope);

        User user = new User();
        user.setId(id);
        user.setVersion(existing.getVersion());
        user.setPassword(SecurityUtils.encryptPassword(CommonConstants.DEFAULT_PASSWORD));
        user.setUpdateBy(SecurityUtils.getUserId());
        if (userMapper.updateById(user) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }
        tokenService.invalidateSessionAfterCommit(existing.getUsername());

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String kick(Long id) {
        DataPermissionContext scope = dataPermissionHandler.getCurrentUserDataPermission();
        User user = userDataAccess.getForUpdate(id, scope);
        userDataAccess.checkSensitiveTarget(user, scope);

        tokenService.invalidateSession(user.getUsername());

        return CommonConstants.SUCCESS_MESSAGE;
    }

    /**
     * 校验并去重请求中的角色ID
     *
     * @param roleIds 请求中的角色ID列表
     * @return 去重后的角色ID集合
     */
    private Set<Long> requestedRoles(List<Long> roleIds) {
        if (roleIds == null) {
            return Collections.emptySet();
        }
        if (roleIds.stream().anyMatch(Objects::isNull)) {
            throw new BusinessException("角色ID不能为空");
        }
        return new HashSet<>(roleIds);
    }

    /**
     * 按新增和撤销差量更新用户角色
     *
     * @param userId 目标用户ID
     * @param requested 请求保存的角色ID集合
     * @param scope 当前用户的数据权限上下文
     */
    private void updateUserRoles(Long userId, Set<Long> requested, DataPermissionContext scope) {
        Set<Long> current = userRoleMapper.selectList(new LambdaQueryWrapper<UserRole>()
                        .eq(UserRole::getUserId, userId).last("FOR UPDATE")).stream()
                .map(UserRole::getRoleId)
                .collect(Collectors.toSet());
        Set<Long> added = new HashSet<>(requested);
        added.removeAll(current);
        Set<Long> removed = new HashSet<>(current);
        removed.removeAll(requested);

        userDataAccess.checkRoleChanges(scope, added, removed);
        if (!removed.isEmpty()) {
            userRoleMapper.delete(new LambdaQueryWrapper<UserRole>()
                    .eq(UserRole::getUserId, userId).in(UserRole::getRoleId, removed));
        }
        insertUserRole(userId, added);
    }

    /**
     * 新增用户与角色的关联
     *
     * @param userId 目标用户ID
     * @param roleIds 待新增的角色ID集合
     */
    private void insertUserRole(Long userId, Set<Long> roleIds) {
        for (Long roleId : roleIds) {
            UserRole userRole = new UserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(roleId);
            userRoleMapper.insert(userRole);
        }
    }

    private void setOnlineStatus(List<UserVO> userList) {
        if (ObjectUtils.isEmpty(userList)) {
            return;
        }

        Set<String> online = tokenService.onlineUsers(userList.stream().map(UserVO::getUsername)
                .collect(Collectors.toList()));
        userList.forEach(user -> user.setOnline(online.contains(user.getUsername())));
    }

    private void setRoleInfo(List<UserVO> records) {
        if (ObjectUtils.isEmpty(records)) {
            return;
        }

        List<Long> ids = records.stream().map(UserVO::getId).collect(Collectors.toList());
        Map<Long, UserVO> users = userRoleMapper.selectRolesByUsers(ids).stream()
                .collect(Collectors.toMap(UserVO::getId, user -> user));
        for (UserVO user : records) {
            UserVO bound = users.get(user.getId());
            user.setRoleList(bound == null ? Collections.emptyList() : bound.getRoleList());
        }
    }

    private void setDeptInfo(List<UserVO> records) {
        if (ObjectUtils.isEmpty(records)) {
            return;
        }

        // 批量查询部门信息，避免 N+1
        List<Long> deptIds = records.stream()
                .map(UserVO::getDeptId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());

        if (deptIds.isEmpty()) {
            return;
        }

        List<Dept> depts = deptMapper.selectByIds(deptIds);
        Map<Long, Dept> deptMap = depts.stream()
                .collect(Collectors.toMap(Dept::getId, d -> d, (a, b) -> a));

        for (UserVO userVo : records) {
            if (userVo.getDeptId() != null) {
                Dept dept = deptMap.get(userVo.getDeptId());
                if (dept != null) {
                    userVo.setDeptName(dept.getDeptName());
                    userVo.setDept(dept);
                }
            }
        }
    }
}
