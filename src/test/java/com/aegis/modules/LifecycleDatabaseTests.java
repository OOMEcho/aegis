package com.aegis.modules;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.mp.MybatisPlusConfig;
import com.aegis.config.mp.MPMetaObjectHandler;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.aegis.modules.dict.domain.dto.DictionaryDTO;
import com.aegis.modules.dict.mapper.DictionaryMapper;
import com.aegis.modules.dict.service.impl.DictionaryServiceImpl;
import com.aegis.modules.menu.mapper.MenuMapper;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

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
        config.addMapper(UserMapper.class);
        config.addMapper(MenuMapper.class);
        config.addMapper(DictionaryMapper.class);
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
    void deletedMenuKeysAreReusable() throws Exception {
        MenuMapper menus = session.getMapper(MenuMapper.class);
        assertThat(menus.selectMenuByUserId(1L)).isNotEmpty();
        String menu = "INSERT INTO t_menu(id,menu_code,menu_name,name,path,menu_type) VALUES(903,'demo','demo','Demo','/test','M')";
        sql.execute(menu);
        assertThat(menus.deleteById(903L)).isOne();
        sql.execute(menu);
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
