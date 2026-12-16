package com.aegis.modules;

import com.aegis.modules.log.mapper.SysLoginLogMapper;
import com.aegis.modules.log.mapper.SysOperateLogMapper;
import com.aegis.modules.log.task.LogRetentionTask;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.mockito.Mockito.*;

class LogRetentionTests {
    private final SysLoginLogMapper login = mock(SysLoginLogMapper.class);
    private final SysOperateLogMapper operation = mock(SysOperateLogMapper.class);

    @Test
    void nonPositivePeriodsNeverDelete() {
        new LogRetentionTask(login, operation, 0, -1).clean();
        verifyNoInteractions(login, operation);
    }

    @Test
    void purgesOnlyConfiguredCategoryInBatches() {
        when(login.deleteExpired(any())).thenReturn(1000, 10);
        new LogRetentionTask(login, operation, 90, 0).clean();
        verify(login, times(2)).deleteExpired(LocalDate.now().minusDays(90).atStartOfDay());
        verifyNoInteractions(operation);
    }
}
