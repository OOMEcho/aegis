package com.aegis.modules;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.mp.MPMetaObjectHandler;
import com.aegis.config.mp.MybatisPlusConfig;
import com.aegis.modules.dept.mapper.DeptMapper;
import com.aegis.modules.dept.service.impl.DeptServiceImpl;
import com.aegis.modules.dict.domain.dto.DictionaryDTO;
import com.aegis.modules.dict.mapper.DictionaryMapper;
import com.aegis.modules.dict.service.impl.DictionaryServiceImpl;
import com.aegis.modules.menu.mapper.MenuMapper;
import com.aegis.modules.permission.mapper.PermissionMapper;
import com.aegis.modules.permission.service.impl.PermissionServiceImpl;
import com.aegis.modules.resource.mapper.ResourceMapper;
import com.aegis.modules.role.domain.dto.RoleDTO;
import com.aegis.modules.role.mapper.RoleDeptMapper;
import com.aegis.modules.role.mapper.RoleMapper;
import com.aegis.modules.role.service.RoleConvertImpl;
import com.aegis.modules.role.service.impl.RoleServiceImpl;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.modules.whitelist.mapper.WhitelistMapper;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

/**
 * 数据删除、关联清理及唯一约束测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class LifecycleDatabaseTests {

    private SqlSession session;
    private Statement sql;

    @BeforeEach
    void loadSchemaAndSeed() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        MybatisConfiguration config = new MybatisConfiguration(
                new Environment("lifecycle", new JdbcTransactionFactory(), source));
        GlobalConfigUtils.getGlobalConfig(config).setMetaObjectHandler(new MPMetaObjectHandler());
        config.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
        for (Class<?> mapper : new Class<?>[]{UserMapper.class, RoleMapper.class, MenuMapper.class,
                ResourceMapper.class, WhitelistMapper.class, DictionaryMapper.class,
                PermissionMapper.class, DeptMapper.class, RoleDeptMapper.class}) {
            config.addMapper(mapper);
        }
        session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
        Connection db = session.getConnection();
        // 去掉 H2 不支持的物理存储选项和普通索引，保留主键和全部唯一约束。
        String schema = script("aegis.sql").replaceAll(" ENGINE = InnoDB[^;]+;", ";")
                .replace(" USING BTREE", "").replaceAll("(?m)^ +INDEX .*\\R", "")
                .replaceAll(",\\s*\\)", ")").replaceAll("UNIQUE KEY [^ ]+ ", "UNIQUE ");
        RunScript.execute(db, new StringReader(schema));
        RunScript.execute(db, new StringReader(script("data.sql")));
        sql = db.createStatement();
    }

    private String script(String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get("src/main/resources/script", name)), StandardCharsets.UTF_8);
    }

    @AfterEach
    void close() {
        if (session != null) session.close();
    }

    @Test
    void retiredAccountsReserveNamesButReleaseContacts() throws Exception {
        UserMapper users = session.getMapper(UserMapper.class);
        sql.execute("INSERT INTO t_user(id, username, password, email, phone) VALUES "
                + "(100,'former','x','test@example.org','12345678901')");
        assertThat(users.retireUser(100L, 1L)).isOne();
        assertThat(users.selectById(100L)).isNull();
        assertThat(users.countByUsernameIncludingDeleted("former")).isOne();
        assertThat(users.loadSessionUser("former")).isNull();
        users.checkContacts(null, "test@example.org", "12345678901");
        sql.execute("INSERT INTO t_user(id, username, password, email, phone) VALUES "
                + "(101,'newuser','x','test@example.org','12345678901')");
        assertThatThrownBy(() -> users.checkContacts(null, "test@example.org", null))
                .isInstanceOf(BusinessException.class);
        User user = users.selectById(101L);
        user.setPhone("");
        users.updateProfileFields(user);
        assertThat(users.selectById(101L).getPhone()).isNull();
        assertThatThrownBy(() -> sql.execute("INSERT INTO t_user(username,password) VALUES ('former','x')"))
                .isInstanceOf(SQLException.class).extracting("SQLState").isEqualTo("23505");
    }

    @Test
    void deletedConfigurationKeysAreReusable() throws Exception {
        ResourceMapper resources = session.getMapper(ResourceMapper.class);
        assertThat(resources.getAllResource()).isNotEmpty();
        WhitelistMapper whitelist = session.getMapper(WhitelistMapper.class);
        MenuMapper menus = session.getMapper(MenuMapper.class);
        assertThat(menus.selectMenuByUserId(1L)).isNotEmpty();
        assertThat(session.getMapper(PermissionMapper.class).selectPermCodesByUserId(1L)).isNotEmpty();
        String resource = "INSERT INTO t_resource(id,request_method,request_uri,perm_code) VALUES(901,'GET','/test','demo')";
        String rule = "INSERT INTO t_whitelist(id,request_method,request_uri) VALUES(902,'GET','/test')";
        String menu = "INSERT INTO t_menu(id,menu_code,menu_name,name,path,menu_type) VALUES(903,'demo','demo','Demo','/test','M')";
        for (String insert : new String[]{resource, rule, menu}) sql.execute(insert);
        resources.deleteById(901L);
        whitelist.deleteById(902L);
        menus.deleteById(903L);
        for (String insert : new String[]{resource, rule, menu}) sql.execute(insert);
    }

    @Test
    void roleCodeCannotBeChangedOrReusedAfterLogicalDeletion() throws Exception {
        sql.execute("INSERT INTO t_role(id,role_name,role_code) VALUES(904,'Demo','demo')");
        RoleMapper roles = session.getMapper(RoleMapper.class);
        RoleServiceImpl service = new RoleServiceImpl(roles, null, null, null,
                new RoleConvertImpl(), null, null, null);
        RoleDTO edit = new RoleDTO();
        edit.setId(904L);
        edit.setRoleName("Demo");
        edit.setVersion(1);
        edit.setRoleCode("changed");
        assertThatThrownBy(() -> service.update(edit)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("角色编码创建后不可修改");
        assertThat(roles.selectById(904L).getRoleCode()).isEqualTo("demo");

        assertThat(roles.deleteById(904L)).isOne();
        assertThat(roles.selectById(904L)).isNull();
        RoleDTO create = new RoleDTO();
        create.setRoleName("Other");
        create.setRoleCode("demo");
        assertThatThrownBy(() -> service.add(create)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("角色编码");
        assertDuplicate("INSERT INTO t_role(id,role_name,role_code) VALUES(905,'Other','demo')");
    }

    @Test
    void resourceAndWhitelistEnforceMethodAndPathIndependently() throws Exception {
        String resource = "INSERT INTO t_resource(request_method,request_uri,perm_code) VALUES ";
        String whitelist = "INSERT INTO t_whitelist(request_method,request_uri) VALUES ";
        for (String method : new String[]{"GET", "POST", "ALL"}) {
            sql.execute(resource + "('" + method + "','/demo','first')");
            sql.execute(whitelist + "('" + method + "','/demo')");
        }
        assertDuplicate(resource + "('GET','/demo','second')");
        assertDuplicate(whitelist + "('GET','/demo')");
    }

    private void assertDuplicate(String insert) {
        assertThatThrownBy(() -> sql.execute(insert))
                .isInstanceOf(SQLException.class).extracting("SQLState").isEqualTo("23505");
    }

    @Test
    void disablingPermissionHidesMenuAndSessionGrantUntilReenabled() throws Exception {
        sql.execute("INSERT INTO t_permission(id,perm_code,perm_name,perm_type,status) "
                + "VALUES(907,'demo:page','Demo','M','0')");
        sql.execute("INSERT INTO t_menu(id,menu_code,menu_name,name,path,menu_type,status) "
                + "VALUES(908,'demo','Demo','Demo','/demo','M','0')");
        sql.execute("INSERT INTO t_menu_permission(menu_id,perm_code) VALUES(908,'demo:page')");
        sql.execute("INSERT INTO t_role_permission(role_id,perm_code) "
                + "SELECT role_id,'demo:page' FROM t_user_role WHERE user_id=1");
        PermissionMapper permissions = session.getMapper(PermissionMapper.class);
        PermissionServiceImpl service = new PermissionServiceImpl(permissions, null);
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(1L);
            assertDemoAccess(true);
            service.effective(907L);
            assertDemoAccess(false);
            service.effective(907L);
            assertDemoAccess(true);
        }
    }

    private void assertDemoAccess(boolean enabled) {
        assertThat(session.getMapper(PermissionMapper.class).selectPermCodesByUserId(1L)
                .contains("demo:page")).isEqualTo(enabled);
        assertThat(session.getMapper(UserMapper.class).loadSessionUser("admin")
                .getPermCodeList().contains("demo:page")).isEqualTo(enabled);
        assertThat(session.getMapper(MenuMapper.class).selectMenuByUserId(1L)
                .stream().anyMatch(menu -> menu.getId().equals(908L))).isEqualTo(enabled);
    }

    @Test
    void removingDepartmentAlsoRemovesRoleScopeReference() throws Exception {
        sql.execute("INSERT INTO t_dept(id,dept_name) VALUES(905,'Demo')");
        sql.execute("INSERT INTO t_role_dept(role_id,dept_id) VALUES(1,905)");
        RoleDeptMapper links = session.getMapper(RoleDeptMapper.class);
        new DeptServiceImpl(session.getMapper(DeptMapper.class), session.getMapper(UserMapper.class), links, null)
                .delete(905L);
        assertThat(sql.executeQuery("SELECT 1 FROM t_role_dept WHERE dept_id=905").next()).isFalse();
    }

    @Test
    void disabledDictionaryValueStaysReserved() throws Exception {
        String insert = "INSERT INTO t_dictionary(id,dict_name,dict_type,dict_label,dict_value,status) "
                + "VALUES(906,'Demo','DEMO','Old','a','1')";
        sql.execute(insert);
        assertThatThrownBy(() -> sql.execute(insert.replace("906", "907").replace("Old", "New")))
                .isInstanceOf(SQLException.class).extracting("SQLState").isEqualTo("23505");
        DictionaryDTO dto = new DictionaryDTO();
        dto.setId(906L);
        dto.setDictType("DEMO");
        dto.setDictValue("b");
        DictionaryServiceImpl service = new DictionaryServiceImpl(session.getMapper(DictionaryMapper.class), null);
        assertThatThrownBy(() -> service.update(dto)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("不可修改");
    }
}
