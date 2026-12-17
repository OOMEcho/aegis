package com.aegis.modules;

import com.aegis.config.mp.MybatisPlusConfig;
import com.aegis.modules.log.domain.dto.SysLoginLogDTO;
import com.aegis.modules.log.domain.dto.SysOperateLogDTO;
import com.aegis.modules.log.mapper.SysLoginLogMapper;
import com.aegis.modules.log.mapper.SysOperateLogMapper;
import com.aegis.modules.log.service.impl.SysLoginLogServiceImpl;
import com.aegis.modules.log.service.impl.SysOperateLogServiceImpl;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.h2.jdbcx.JdbcDataSource;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Statement;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 日志分批导出及排序测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class LogExportTests {

    private SqlSession session;
    private Statement sql;

    @BeforeEach
    void open() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL");
        MybatisConfiguration config = new MybatisConfiguration(
                new Environment("export", new JdbcTransactionFactory(), source));
        config.addInterceptor(new MybatisPlusConfig().mybatisPlusInterceptor());
        config.addMapper(SysLoginLogMapper.class);
        config.addMapper(SysOperateLogMapper.class);
        session = new MybatisSqlSessionFactoryBuilder().build(config).openSession();
        String schema = new String(Files.readAllBytes(Paths.get("src/main/resources/script/aegis.sql")), StandardCharsets.UTF_8)
                .replaceAll(" ENGINE = InnoDB[^;]+;", ";").replace(" USING BTREE", "")
                .replaceAll("(?m)^ +INDEX .*\\R", "").replaceAll(",\\s*\\)", ")")
                .replaceAll("UNIQUE KEY [^ ]+ ", "UNIQUE ");
        RunScript.execute(session.getConnection(), new StringReader(schema));
        sql = session.getConnection().createStatement();
    }

    @AfterEach
    void close() {
        if (session != null) session.close();
    }

    @Test
    void repeatExportReadsChangesInSameSession() throws Exception {
        sql.execute("INSERT INTO t_sys_login_log(id,login_username) VALUES (1,'before')");
        SysLoginLogServiceImpl service = new SysLoginLogServiceImpl(session.getMapper(SysLoginLogMapper.class));
        service.export(new SysLoginLogDTO(), new MockHttpServletResponse());
        // 用同一连接绕过 Mapper 写入，避免更新语句自动清空 MyBatis 缓存。
        sql.execute("UPDATE t_sys_login_log SET login_username='after' WHERE id=1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.export(new SysLoginLogDTO(), response);
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(book.getSheetAt(0).getRow(1).getCell(0).getStringCellValue()).isEqualTo("after");
        }
    }

    @Test
    void loginExportKeepsFilterAndOrdersByTimeThenIdAcrossBatches() throws Exception {
        sql.execute("INSERT INTO t_sys_login_log(id,login_username,login_time) "
                + "SELECT X, CONCAT('login',X), '2026-01-02' FROM SYSTEM_RANGE(1,1001)");
        sql.execute("INSERT INTO t_sys_login_log(id,login_username,login_time,login_status) VALUES "
                + "(1002,'older','2026-01-01','0'),(1003,'excluded','2026-01-01','1')");
        SysLoginLogDTO dto = new SysLoginLogDTO();
        dto.setLoginStatus("0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new SysLoginLogServiceImpl(session.getMapper(SysLoginLogMapper.class)).export(dto, response);
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1002);
            for (int i = 1; i <= 1001; i++) {
                assertThat(book.getSheetAt(0).getRow(i).getCell(0).getStringCellValue()).isEqualTo("login" + (1002 - i));
            }
            assertThat(book.getSheetAt(0).getRow(1002).getCell(0).getStringCellValue()).isEqualTo("older");
        }
    }

    @Test
    void operationExportPreservesTraceAndStopsAtExactBatchBoundary() throws Exception {
        sql.execute("INSERT INTO t_sys_operate_log(id,trace_id,business_type,operate_time) "
                + "SELECT X, CONCAT('trace',X), 1, '2026-01-02' FROM SYSTEM_RANGE(1,1000)");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new SysOperateLogServiceImpl(session.getMapper(SysOperateLogMapper.class)).export(new SysOperateLogDTO(), response);
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(book.getNumberOfSheets()).isOne();
            assertThat(book.getSheetAt(0).getLastRowNum()).isEqualTo(1000);
            assertThat(book.getSheetAt(0).getRow(1000).getCell(0).getStringCellValue()).isEqualTo("trace1");
        }
    }
}
