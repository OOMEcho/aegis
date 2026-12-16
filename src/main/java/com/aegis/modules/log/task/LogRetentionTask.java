package com.aegis.modules.log.task;

import com.aegis.modules.log.mapper.SysLoginLogMapper;
import com.aegis.modules.log.mapper.SysOperateLogMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.function.ToIntFunction;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "task.log-retention", name = "enabled", havingValue = "true")
public class LogRetentionTask {
    private final SysLoginLogMapper login;
    private final SysOperateLogMapper operation;
    private final int loginDays;
    private final int operationDays;

    public LogRetentionTask(SysLoginLogMapper login, SysOperateLogMapper operation,
                            @Value("${task.log-retention.login-days:0}") int loginDays,
                            @Value("${task.log-retention.operation-days:0}") int operationDays) {
        this.login = login;
        this.operation = operation;
        this.loginDays = loginDays;
        this.operationDays = operationDays;
    }

    @Scheduled(cron = "${task.log-retention.cron:0 0 3 * * ?}")
    public void clean() {
        LocalDate today = LocalDate.now();
        purge("登录", today, loginDays, login::deleteExpired);
        purge("操作", today, operationDays, operation::deleteExpired);
    }

    private void purge(String category, LocalDate today, int days, ToIntFunction<LocalDateTime> deleteBatch) {
        if (days <= 0) {
            return;
        }
        LocalDateTime cutoff = today.minusDays(days).atStartOfDay();
        long total = 0;
        try {
            int deleted;
            do {
                deleted = deleteBatch.applyAsInt(cutoff);
                total += deleted;
            } while (deleted == 1000 && !Thread.currentThread().isInterrupted());
            log.info("{}日志清理完成，截止时间={}，删除条数={}", category, cutoff, total);
        } catch (RuntimeException e) {
            log.error("{}日志清理中断，已删除{}条", category, total, e);
        }
    }
}
