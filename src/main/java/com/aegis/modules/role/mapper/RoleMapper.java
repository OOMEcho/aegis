package com.aegis.modules.role.mapper;

import com.aegis.common.datascope.DataPermissionContext;
import com.aegis.modules.role.domain.dto.UserAndRoleQueryDTO;
import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.user.domain.vo.UserVO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Set;

/**
 * 针对表【t_role(角色信息表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @see Role
 */
public interface RoleMapper extends BaseMapper<Role> {

    /**
     * 根据角色编码统计角色数量，包含已逻辑删除的角色
     *
     * @param code 角色编码
     * @return 角色数量
     */
    int countByCodeIncludingDeleted(@Param("code") String code);

    /**
     * 获取用户通过启用角色获准访问的自定义部门
     *
     * @param userId 用户ID
     * @return 自定义部门ID集合
     */
    Set<Long> getCustomDeptIds(@Param("userId") Long userId);

    /**
     * 查询用户持有的启用角色及其数据范围
     *
     * @param userId 用户ID
     * @return 启用角色列表
     */
    List<Role> getEnabledUserRoles(@Param("userId") Long userId);

    /**
     * 分页查询已分配用户列表
     *
     * @param dto 查询参数
     * @param scope 当前用户的数据权限上下文
     * @return 用户列表
     */
    List<UserVO> allocatedList(@Param("dto") UserAndRoleQueryDTO dto,
                               @Param("scope") DataPermissionContext scope);

    /**
     * 分页查询未分配用户列表
     *
     * @param dto 查询参数
     * @param scope 当前用户的数据权限上下文
     * @return 用户列表
     */
    List<UserVO> unallocatedList(@Param("dto") UserAndRoleQueryDTO dto,
                               @Param("scope") DataPermissionContext scope);
}
