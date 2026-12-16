package com.aegis.modules.notice;

import com.aegis.modules.notice.domain.dto.NoticeDTO;
import com.aegis.modules.notice.domain.entity.Notice;
import com.aegis.modules.notice.mapper.NoticeMapper;
import com.aegis.modules.notice.mapper.NoticeUserMapper;
import com.aegis.modules.notice.service.NoticeConvert;
import com.aegis.modules.notice.service.NoticeService;
import com.aegis.modules.notice.service.impl.NoticeServiceImpl;
import com.aegis.utils.SecurityUtils;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import java.sql.Connection;
import java.sql.Statement;
import java.util.Collections;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 通知编辑、草稿及立即发布的回归测试
 */
class NoticePublicationTests {

    private final NoticeMapper noticeMapper = mock(NoticeMapper.class);
    private final NoticeUserMapper noticeUserMapper = mock(NoticeUserMapper.class);
    private final NoticeConvert convert = mock(NoticeConvert.class);
    private final NoticeServiceImpl service = new NoticeServiceImpl(noticeMapper, noticeUserMapper, convert);

    @Test
    void scheduledPublicationRechecksTimeAfterLocking() {
        Notice postponed = new Notice();
        postponed.setStatus("0");
        postponed.setTargetType(1);
        postponed.setPublishTime(new Date(System.currentTimeMillis() + 60000));
        when(noticeMapper.selectOne(any())).thenReturn(postponed);

        service.doPublish(10L, null);

        verifyNoInteractions(noticeUserMapper);
        assertThat(postponed.getStatus()).isEqualTo("0");
    }

    @Test
    void staleDraftCannotOverwritePublishedContent() {
        NoticeDTO dto = new NoticeDTO();
        dto.setId(10L);
        dto.setVersion(1);
        Notice existing = new Notice();
        existing.setVersion(2);
        when(noticeMapper.selectOne(any())).thenReturn(existing);
        assertThatThrownBy(() -> service.update(dto)).hasMessageContaining("刷新");
        verifyNoInteractions(convert, noticeUserMapper);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void editorWithoutPublishPermissionSavesDraft() {
        NoticeDTO dto = new NoticeDTO();
        Notice notice = new Notice();
        notice.setTargetType(1);
        when(convert.toNotice(dto)).thenReturn(notice);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            service.add(dto);
        }

        verify(noticeMapper).insert(notice);
        verifyNoInteractions(noticeUserMapper);
        assertThat(notice.getStatus()).isEqualTo("0");
        assertThat(notice.getPublishTime()).isNull();
    }

    @Test
    void publisherCanSendImmediately() {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "publisher", null, Collections.singletonList(new SimpleGrantedAuthority("system:notice:publish"))));
        NoticeDTO dto = new NoticeDTO();
        Notice notice = new Notice();
        notice.setId(10L);
        notice.setTargetType(1);
        when(convert.toNotice(dto)).thenReturn(notice);
        when(noticeUserMapper.selectAllUserIds()).thenReturn(Collections.singletonList(8L));

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            service.add(dto);
        }

        assertThat(notice.getStatus()).isEqualTo("1");
        assertThat(notice.getPublishTime()).isNotNull();
        verify(noticeUserMapper).insert(anyList());
    }

    @Test
    void scheduledPublicationRollsBackStatusIfRecipientsCannotBeSaved() throws Exception {
        JdbcDataSource source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:notice_publication;MODE=MySQL");
        try (Connection keepAlive = source.getConnection(); Statement setup = keepAlive.createStatement()) {
            setup.execute("CREATE TABLE notice_status (id BIGINT PRIMARY KEY, status CHAR(1))");
            setup.execute("INSERT INTO notice_status VALUES (10, '0')");
            JdbcTemplate jdbc = new JdbcTemplate(source);

            Notice pending = new Notice();
            pending.setId(10L);
            pending.setStatus("0");
            pending.setPublishTime(new Date(0));
            pending.setTargetType(1);
            when(noticeMapper.selectOne(any())).thenReturn(pending);
            when(noticeMapper.updateById(pending)).thenAnswer(call ->
                    jdbc.update("UPDATE notice_status SET status = ? WHERE id = ?", pending.getStatus(), 10L));
            when(noticeUserMapper.selectAllUserIds()).thenReturn(Collections.singletonList(8L));
            when(noticeUserMapper.insert(anyList())).thenThrow(new IllegalStateException("保存收件人失败"));

            ProxyFactory factory = new ProxyFactory(service);
            TransactionInterceptor interceptor = new TransactionInterceptor();
            interceptor.setTransactionManager(new DataSourceTransactionManager(source));
            interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
            factory.addAdvice(interceptor);
            NoticeService transactionalService = (NoticeService) factory.getProxy();

            assertThatThrownBy(() -> transactionalService.doPublish(10L, null))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(jdbc.queryForObject("SELECT status FROM notice_status WHERE id = 10", String.class))
                    .isEqualTo("0");
        }
    }

    @Test
    void editingPublishedNoticeDoesNotChangeDeliveryOrSendAgain() {
        NoticeDTO dto = new NoticeDTO();
        dto.setId(10L);
        dto.setVersion(2);
        Notice published = new Notice();
        published.setVersion(2);
        published.setStatus("1");
        when(noticeMapper.selectOne(any())).thenReturn(published);

        Notice editable = new Notice();
        editable.setId(10L);
        editable.setNoticeTitle("修改标题");
        editable.setTargetType(1);
        editable.setStatus("0");
        when(convert.toNotice(dto)).thenReturn(editable);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            service.update(dto);
        }

        verify(noticeMapper).updateById(editable);
        verifyNoInteractions(noticeUserMapper);
        assertThat(editable.getStatus()).isNull();
        assertThat(editable.getTargetType()).isNull();
    }
}
