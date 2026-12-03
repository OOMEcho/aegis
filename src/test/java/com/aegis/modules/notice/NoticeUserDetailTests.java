package com.aegis.modules.notice;

import com.aegis.common.exception.BusinessException;
import com.aegis.modules.notice.mapper.NoticeUserMapper;
import com.aegis.modules.notice.service.impl.NoticeUserServiceImpl;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

/**
 * 我的通知详情可见范围及已读状态测试
 */
class NoticeUserDetailTests {

    @Test
    void onlyReceivedPublishedNoticeCanBeReadAndMarked() throws SQLException {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:notice_user_detail;MODE=MySQL");

        try (var setup = dataSource.getConnection(); var sql = setup.createStatement()) {
            sql.execute("""
                    CREATE TABLE t_notice (
                        id BIGINT PRIMARY KEY, notice_title VARCHAR(64), notice_type VARCHAR(8),
                        notice_content VARCHAR(100), publish_time TIMESTAMP, create_time TIMESTAMP,
                        deleted INT NOT NULL, status CHAR(1) NOT NULL
                    )
                    """);
            sql.execute("""
                    CREATE TABLE t_notice_user (
                        id BIGINT PRIMARY KEY, notice_id BIGINT NOT NULL, user_id BIGINT NOT NULL,
                        read_flag INT DEFAULT 0, read_time TIMESTAMP, UNIQUE (notice_id, user_id)
                    )
                    """);
            sql.execute("""
                    INSERT INTO t_notice (id, notice_content, deleted, status) VALUES
                    (1, '已发布', 0, '1'), (2, '其他收件人', 0, '1'), (3, '草稿', 0, '0'),
                    (4, '已撤回', 0, '2'), (5, '已删除', 1, '1')
                    """);
            sql.execute("""
                    INSERT INTO t_notice_user (id, notice_id, user_id) VALUES
                    (1, 1, 10), (2, 1, 20), (3, 2, 20), (4, 3, 10), (5, 4, 10), (6, 5, 10)
                    """);

            var configuration = new MybatisConfiguration(
                    new Environment("notice-user-detail", new JdbcTransactionFactory(), dataSource));
            configuration.addMapper(NoticeUserMapper.class);
            var factory = new MybatisSqlSessionFactoryBuilder().build(configuration);

            try (var session = factory.openSession(); var security = mockStatic(SecurityUtils.class)) {
                security.when(SecurityUtils::getUserId).thenReturn(10L);
                NoticeUserMapper mapper = session.getMapper(NoticeUserMapper.class);
                var service = new NoticeUserServiceImpl(mapper);

                for (Long id : List.of(2L, 3L, 4L, 5L, 99L)) {
                    assertThatThrownBy(() -> service.detail(id))
                            .isInstanceOf(BusinessException.class).hasMessage("通知不存在");
                }

                var detail = service.detail(1L);
                assertThat(detail.getNoticeContent()).isEqualTo("已发布");
                assertThat(detail.getReadFlag()).isEqualTo(1);
                assertThat(detail.getReadTime()).isNotNull();
                session.commit();

                assertThat(mapper.selectById(1L).getReadFlag()).isEqualTo(1);
                for (long id = 2L; id <= 6L; id++) {
                    assertThat(mapper.selectById(id).getReadFlag()).isZero();
                }
            }
        }
    }
}
