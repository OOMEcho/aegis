package com.aegis.modules.user.mapper;

import com.aegis.common.exception.BusinessException;
import com.aegis.modules.user.domain.entity.User;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import org.apache.ibatis.annotations.Param;

/**
 * 针对表【t_user(用户信息表)】的数据库操作Mapper
 *
 * @author xuesong.lei
 * @since 2025-08-30
 * @Entity: com.aegis.modules.user.domain.entity.User
 */
public interface UserMapper extends BaseMapper<User> {

    default void checkContacts(Long userId, String email, String phone) {
        LambdaQueryWrapper<User> query = new LambdaQueryWrapper<>();
        query.ne(userId != null, User::getId, userId)
                .and(w -> {
                    w.eq(User::getEmail, email);
                    if (StringUtils.isNotBlank(phone)) {
                        w.or().eq(User::getPhone, phone);
                    }
                });
        if (selectCount(query) > 0) {
            throw new BusinessException("手机号或邮箱已存在");
        }
    }

    /** 未提交手机号时保留原值，表单明确清空时写入 NULL。 */
    default void updateProfileFields(User user) {
        boolean clearPhone = user.getPhone() != null && StringUtils.isBlank(user.getPhone());
        if (clearPhone) {
            user.setPhone(null);
        }
        if (updateById(user) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }
        if (clearPhone) {
            update(null, new LambdaUpdateWrapper<User>()
                    .eq(User::getId, user.getId()).set(User::getPhone, null));
        }
    }

    /** 用户名在账号删除后仍保留。 */
    int countByUsernameIncludingDeleted(@Param("username") String username);

    int retireUser(@Param("id") Long id, @Param("operatorId") Long operatorId);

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
