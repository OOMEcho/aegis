package com.aegis.common.datascope;

import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

/**
 * 数据权限AOP切面
 *
 * @author xuesong.lei
 * @since 2025-09-11
 */
@Aspect
@Component
@RequiredArgsConstructor
public class DataPermissionAspect {

    private final DataPermissionHandler dataPermissionHandler;

    /**
     * 拦截带有 @DataPermission 注解的方法
     */
    @Around("@annotation(dataPermission)")
    public Object applyDataPermission(ProceedingJoinPoint joinPoint, DataPermission dataPermission) throws Throwable {
        // 检查注解是否启用
        if (!dataPermission.enable()) {
            return joinPoint.proceed();
        }

        // 保存外层权限上下文，计算当前范围时避免把外层条件加到权限查询上
        DataPermissionContextHolder.DataPermissionInfo previous = DataPermissionContextHolder.get();
        DataPermissionContextHolder.clear();
        try {
            // 获取当前用户的数据权限范围，并将其交给同一线程中的 SQL 拦截器
            DataPermissionContext context = dataPermissionHandler.getCurrentUserDataPermission();
            DataPermissionContextHolder.set(context, dataPermission);
            // 执行目标方法，异常交给调用方处理
            return joinPoint.proceed();
        } finally {
            // 退出内层调用时恢复外层权限，最外层调用结束时清除线程变量
            if (previous == null) {
                DataPermissionContextHolder.clear();
            } else {
                DataPermissionContextHolder.set(previous.getContext(), previous.getAnnotation());
            }
        }
    }

    /**
     * 拦截类级别的 @DataPermission 注解
     * 优先级低于方法级别的注解
     */
    @Around("@within(dataPermission) && !@annotation(com.aegis.common.datascope.DataPermission)")
    public Object applyClassLevelDataPermission(ProceedingJoinPoint joinPoint, DataPermission dataPermission) throws Throwable {
        return applyDataPermission(joinPoint, dataPermission);
    }
}
