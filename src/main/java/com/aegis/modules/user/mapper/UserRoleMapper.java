package com.aegis.modules.user.mapper;

import com.aegis.modules.role.domain.entity.Role;
import com.aegis.modules.user.domain.entity.UserRole;
import com.aegis.modules.user.domain.vo.UserVO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 针对表【t_user_role(用户和角色关联表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @see UserRole
 */
public interface UserRoleMapper extends BaseMapper<UserRole> {

    /**
     * 批量查询用户绑定的启用角色
     *
     * @param ids 用户ID集合
     * @return 包含用户ID及角色列表的用户信息集合
     */
    List<UserVO> selectRolesByUsers(@Param("ids") List<Long> ids);

    /**
     * 查询用户已绑定的角色，编辑回显时保留停用角色
     *
     * @param userId 用户ID
     * @return 未删除的角色列表
     */
    List<Role> selectBoundRoles(Long userId);

    /**
     * 根据用户ID获取角色列表
     *
     * @param userId 用户ID
     * @return 角色列表
     */
    List<Role> selectRoleByUserId(Long userId);
}
