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
 * @Entity: com.aegis.modules.user.domain.entity.UserRole
 */
public interface UserRoleMapper extends BaseMapper<UserRole> {

    List<UserVO> selectRolesByUsers(@Param("ids") List<Long> ids);

    /** 编辑回显保留停用角色，认证和权限计算仍只读取启用角色。 */
    List<Role> selectBoundRoles(Long userId);

    /**
     * 根据用户ID获取角色列表
     *
     * @param userId 用户ID
     * @return 角色列表
     */
    List<Role> selectRoleByUserId(Long userId);
}




