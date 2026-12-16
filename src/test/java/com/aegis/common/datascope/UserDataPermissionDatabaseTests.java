package com.aegis.common.datascope;

import com.aegis.common.domain.vo.PageVO;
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
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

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
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:user_data_permission;MODE=MySQL");
        try (Connection setup = dataSource.getConnection(); Statement sql = setup.createStatement()) {
            sql.execute("CREATE TABLE t_user ( "
                    + "id BIGINT PRIMARY KEY, create_by BIGINT, update_by BIGINT, "
                    + "create_time TIMESTAMP, update_time TIMESTAMP, deleted INT DEFAULT 0, "
                    + "version INT DEFAULT 1, remark VARCHAR(100), dept_id BIGINT, username VARCHAR(16), "
                    + "password VARCHAR(255), nickname VARCHAR(16), email VARCHAR(32), sex CHAR(1), "
                    + "phone VARCHAR(11), avatar VARCHAR(255), status CHAR(1) DEFAULT '0', "
                    + "last_login_ip VARCHAR(32), last_login_time TIMESTAMP "
                    + ") ");
            sql.execute("INSERT INTO t_user (id, dept_id, username) VALUES "
                    + "(7, 20, 'operator'), (8, 10, 'in-scope-1'), (9, 10, 'in-scope-2'), "
                    + "(30, 20, 'out-of-scope') ");

            sql.execute("UPDATE t_user SET create_time='2026-12-16 23:59:59' WHERE id=8");
            sql.execute("UPDATE t_user SET create_time='2026-12-17 00:00:00' WHERE id=9");
            sql.execute("CREATE TABLE t_role(id BIGINT PRIMARY KEY, role_name VARCHAR(20), role_code VARCHAR(20), "
                    + "status CHAR(1), deleted INT, order_num INT)");
            sql.execute("CREATE TABLE t_user_role(user_id BIGINT, role_id BIGINT)");
            sql.execute("INSERT INTO t_role VALUES (1,'active','a','0',0,1),(2,'disabled','b','1',0,2),(3,'deleted','c','0',1,3)");
            sql.execute("INSERT INTO t_user_role VALUES (8,1),(8,2),(8,3),(9,1)");

            MybatisConfiguration configuration = new MybatisConfiguration(
                    new Environment("user-data-permission", new JdbcTransactionFactory(), dataSource));
            configuration.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
            configuration.addMapper(UserMapper.class);
            configuration.addMapper(UserRoleMapper.class);
            SqlSessionFactory factory = new MybatisSqlSessionFactoryBuilder().build(configuration);
            try (SqlSession session = factory.openSession()) {
                UserMapper userMapper = session.getMapper(UserMapper.class);
                DataPermissionHandler permissions = mock(DataPermissionHandler.class);
                DataPermissionContext scope = new DataPermissionContext();
                scope.setUserId(7L);
                scope.setDeptIds(Collections.singleton(10L));
                when(permissions.getCurrentUserDataPermission()).thenReturn(scope);
                UserConvert convert = mock(UserConvert.class);
                when(convert.toUserVo(any(User.class))).thenAnswer(call -> {
                    User user = call.getArgument(0);
                    UserVO view = new UserVO();
                    view.setId(user.getId());
                    view.setUsername(user.getUsername());
                    return view;
                });
                UserDataAccess access = new UserDataAccess(userMapper, mock(RoleMapper.class),
                        mock(DeptMapper.class), mock(PermissionMapper.class));
                UserServiceImpl service = new UserServiceImpl(userMapper, mock(DeptMapper.class), session.getMapper(UserRoleMapper.class),
                        convert, mock(TokenService.class), permissions, access);

                UserDTO filter = new UserDTO();
                filter.setPageSize(1);
                PageVO<UserVO> page = service.pageList(filter);
                assertThat(page.getRecords()).extracting(UserVO::getId).hasSize(1).allMatch(new HashSet<>(Arrays.asList(8L, 9L))::contains);
                assertThat(page.getTotal()).isEqualTo(2L);
                filter.setBeginTime(LocalDate.of(2026, 12, 16));
                filter.setEndTime(filter.getBeginTime());
                PageVO<UserVO> day = service.pageList(filter);
                assertThat(day.getTotal()).isEqualTo(1L);
                assertThat(day.getRecords().get(0).getId()).isEqualTo(8L);
                assertThat(day.getRecords().get(0).getRoleList()).extracting("roleName").containsExactly("active");
                assertThat(service.detail(8L).getRoleList()).extracting("id").containsExactlyInAnyOrder(1L, 2L);
                User stale = userMapper.selectById(8L);
                assertThatThrownBy(() -> service.detail(30L)).isInstanceOf(BusinessException.class);
                assertThatThrownBy(() -> service.updateStatus(30L, "1", 1)).isInstanceOf(BusinessException.class);

                service.updateStatus(8L, "1", 1);
                assertThatThrownBy(() -> service.updateStatus(8L, "1", 1))
                        .isInstanceOf(BusinessException.class).hasMessageContaining("刷新");
                service.updateStatus(8L, "1", 2);
                assertThat(userMapper.selectById(8L).getVersion()).isEqualTo(2);
                stale.setVersion(1);
                stale.setNickname("stale");
                assertThat(userMapper.updateById(stale)).isZero();
                session.commit();
                assertThat(userMapper.selectById(8L).getStatus()).isEqualTo("1");
                assertThat(userMapper.selectById(30L).getStatus()).isEqualTo("0");
            }
        }
    }
}
