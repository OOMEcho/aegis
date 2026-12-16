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

/**
 * 日志清理定时任务器
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "task.log-retention", name = "enabled", havingValue = "true")
public class LogRetentionTask {

    private final SysLoginLogMapper login;

    private final SysOperateLogMapper operation;

    private final int loginDays;

    private final int operationDays;

    /**
     * 初始化日志清理任务
     *
     * @param login 登录日志Mapper
     * @param operation 操作日志Mapper
     * @param loginDays 登录日志保留天数
     * @param operationDays 操作日志保留天数
     */
    public LogRetentionTask(SysLoginLogMapper login, SysOperateLogMapper operation,
                            @Value("${task.log-retention.login-days:0}") int loginDays,
                            @Value("${task.log-retention.operation-days:0}") int operationDays) {
        this.login = login;
        this.operation = operation;
        this.loginDays = loginDays;
        this.operationDays = operationDays;
    }

    /**
     * 按服务所在时区的自然日分别清理过期的登录日志和操作日志
     */
    @Scheduled(cron = "${task.log-retention.cron:0 0 3 * * ?}")
    public void clean() {
        LocalDate today = LocalDate.now();
        purge("登录", today, loginDays, login::deleteExpired);
        purge("操作", today, operationDays, operation::deleteExpired);
    }

    /**
     * 每批最多删除1000条过期日志，保留天数小于等于0时不清理
     *
     * @param category 日志类别
     * @param today 当前日期
     * @param days 保留天数
     * @param deleteBatch 根据截止时间执行单批删除的方法
     */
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
