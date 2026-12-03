package com.aegis.common.datascope;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.mp.MybatisPlusConfig;
import com.aegis.config.security.customize.TokenService;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.user.domain.dto.UserDTO;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.domain.vo.UserVO;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.modules.user.mapper.UserRoleMapper;
import com.aegis.modules.user.service.UserConvert;
import com.aegis.modules.user.service.UserDataAccess;
import com.aegis.modules.user.service.impl.UserServiceImpl;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 使用内存数据库验证用户管理的分页、详情及写入范围
 */
class UserDataPermissionDatabaseTests {

    @Test
    void pageCountDetailsAndWritesUseTheScopeAgainstDatabaseRows() throws SQLException {
        var dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:user_data_permission;MODE=MySQL");
        try (var setup = dataSource.getConnection(); var sql = setup.createStatement()) {
            sql.execute("""
                    CREATE TABLE t_user (
                        id BIGINT PRIMARY KEY, create_by BIGINT, update_by BIGINT,
                        create_time TIMESTAMP, update_time TIMESTAMP, deleted INT DEFAULT 0,
                        version INT DEFAULT 1, remark VARCHAR(100), dept_id BIGINT, username VARCHAR(16),
                        password VARCHAR(255), nickname VARCHAR(16), email VARCHAR(32), sex CHAR(1),
                        phone VARCHAR(11), avatar VARCHAR(255), status CHAR(1) DEFAULT '0',
                        last_login_ip VARCHAR(32), last_login_time TIMESTAMP
                    )
                    """);
            sql.execute("""
                    INSERT INTO t_user (id, dept_id, username) VALUES
                    (7, 20, 'operator'), (8, 10, 'in-scope-1'), (9, 10, 'in-scope-2'),
                    (30, 20, 'out-of-scope')
                    """);

            var configuration = new MybatisConfiguration(
                    new Environment("user-data-permission", new JdbcTransactionFactory(), dataSource));
            configuration.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
            configuration.addMapper(UserMapper.class);
            var factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
            try (var session = factory.openSession()) {
                UserMapper userMapper = session.getMapper(UserMapper.class);
                var permissions = mock(DataPermissionHandler.class);
                var scope = new DataPermissionContext();
                scope.setUserId(7L);
                scope.setDeptIds(Set.of(10L));
                when(permissions.getCurrentUserDataPermission()).thenReturn(scope);
                var convert = mock(UserConvert.class);
                when(convert.toUserVo(any(User.class))).thenAnswer(call -> {
                    var user = call.<User>getArgument(0);
                    var view = new UserVO();
                    view.setId(user.getId());
                    view.setUsername(user.getUsername());
                    return view;
                });
                var access = new UserDataAccess(userMapper, mock(RoleMapper.class),
                        mock(DeptMapper.class), mock(PermissionMapper.class));
                var service = new UserServiceImpl(userMapper, mock(DeptMapper.class), mock(UserRoleMapper.class),
                        convert, mock(TokenService.class), permissions, access);

                var filter = new UserDTO();
                filter.setPageSize(1);
                var page = service.pageList(filter);
                assertThat(page.getRecords()).extracting(UserVO::getId).hasSize(1).allMatch(Set.of(8L, 9L)::contains);
                assertThat(page.getTotal()).isEqualTo(2L);
                assertThat(service.detail(8L).getId()).isEqualTo(8L);
                assertThatThrownBy(() -> service.detail(30L)).isInstanceOf(BusinessException.class);
                assertThatThrownBy(() -> service.updateStatus(30L)).isInstanceOf(BusinessException.class);

                service.updateStatus(8L);
                session.commit();
                assertThat(userMapper.selectById(8L).getStatus()).isEqualTo("1");
                assertThat(userMapper.selectById(30L).getStatus()).isEqualTo("0");
            }
        }
    }
}
