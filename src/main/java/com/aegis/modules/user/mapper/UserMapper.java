package com.aegis.modules.user.mapper;

import com.aegis.modules.user.domain.entity.User;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;

/**
 * 针对表【t_user(用户信息表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @Entity: com.aegis.modules.user.domain.entity.User
 */
public interface UserMapper extends BaseMapper<User> {

    /**
     * 根据用户名加载用户信息
     *
     * @param username 用户名
     * @return 用户信息
     */
    User loadUserByUsername(@Param("username") String username);

    /**
     * 按会话中的用户名精确查询账号及当前接口权限
     *
     * @param username 用户名
     * @return 用户及权限信息
     */
    User loadSessionUser(@Param("username") String username);
}




