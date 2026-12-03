package com.aegis.common.event;

import com.aegis.common.constant.RedisConstants;
import com.aegis.modules.common.domain.dto.UserRegisterDTO;
import com.aegis.modules.log.domain.entity.SysOperateLog;
import com.aegis.modules.log.mapper.SysOperateLogMapper;
import com.aegis.utils.EmailUtils;
import com.aegis.utils.RedisUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 数据变更监听器
 *
 * @author xuesong.lei
 * @since 2025-09-07
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataChangeListener {

    private final RedisUtils redisUtils;

    private final EmailUtils emailUtils;

    private final SysOperateLogMapper sysOperateLogMapper;

    @Async("asyncExecutor")
    @EventListener(DataChangeEvent.class)
    public void onDataChange(DataChangeEvent event) {
        switch (event.getType()) {
            case WHITELIST:
            case RESOURCE:
                // 权限规则由事务提交后的监听器刷新
                break;
            case LOG:
                handleLog(event);
                break;
            case EMAIL:
                handleEmail(event);
                break;
            default:
                log.warn("未知事件类型: {}", event.getType());
        }
    }

    /**
     * 权限配置提交后清除缓存，由后续请求加载已提交的数据
     */
    @TransactionalEventListener(condition = "#a0.type.name() == 'WHITELIST' || #a0.type.name() == 'RESOURCE'")
    public void invalidateSecurityMetadata(DataChangeEvent event) {
        redisUtils.delete(event.getType() == DataChangeEvent.Type.WHITELIST
                ? RedisConstants.WHITELIST : RedisConstants.RESOURCES);
    }

    /**
     * 处理发送注册成功邮件
     */
    private void handleEmail(DataChangeEvent event) {
        UserRegisterDTO logData = (UserRegisterDTO) event.getPayload();
        emailUtils.sendWelcomeEmail(logData.getEmail(), logData.getUsername(), "aegis");
        log.info("注册成功邮件发送完成，描述: {}", event.getDescription());
    }

    /**
     * 处理操作日志入库
     */
    private void handleLog(DataChangeEvent event) {
        SysOperateLog logData = (SysOperateLog) event.getPayload();
        sysOperateLogMapper.insert(logData);
        log.debug("操作日志已保存: {}", logData);
    }
}
