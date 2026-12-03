package com.aegis.common.duplicate;

import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONUtil;
import com.aegis.common.exception.BusinessException;
import com.aegis.common.result.ResultCodeEnum;
import com.aegis.utils.IpUtils;
import com.aegis.utils.RedisUtils;
import com.aegis.utils.RequestUtils;
import com.aegis.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 防重复提交切面
 *
 * @author xuesong.lei
 * @since 2025-08-21
 */
@Aspect
@Slf4j
@Component
@RequiredArgsConstructor
public class DuplicateSubmitAspect {

    private final RedisUtils redisUtils;

    @Pointcut("@annotation(com.aegis.common.duplicate.PreventDuplicateSubmit)")
    public void pointcut() {
    }

    @Around("pointcut()")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        HttpServletRequest request = RequestUtils.getRequest();
        if (request == null) {
            return joinPoint.proceed();
        }

        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
        PreventDuplicateSubmit annotation = method.getAnnotation(PreventDuplicateSubmit.class);
        String redisKey = buildRedisKey(request, method, annotation, joinPoint.getArgs());
        String owner = UUID.randomUUID().toString();

        // 原子设置防重标记，避免并发请求都通过前置检查
        try {
            if (!redisUtils.tryLock(redisKey, owner, annotation.expireSeconds(), TimeUnit.SECONDS)) {
                throw new BusinessException(annotation.message());
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("设置防重复标记失败: {}", redisKey, e);
            throw BusinessException.of(ResultCodeEnum.ERROR);
        }

        try {
            return joinPoint.proceed();
        } catch (BusinessException e) {
            // 业务异常保留标记，避免连续提交
            throw e;
        } catch (Throwable e) {
            // 系统异常允许用户重新提交，只清理本次请求持有的标记
            try {
                redisUtils.unlock(redisKey, owner);
            } catch (Exception cleanupError) {
                log.error("清理防重复标记失败: {}", redisKey, cleanupError);
            }
            throw e;
        }
    }

    /**
     * 构建Redis键
     */
    private String buildRedisKey(HttpServletRequest request, Method method, PreventDuplicateSubmit annotation, Object[] args) {
        StringBuilder keyBuilder = new StringBuilder();
        keyBuilder.append(annotation.keyPrefix()).append(":");

        // URL
        keyBuilder.append(request.getRequestURI()).append(":");

        // IP地址
        String ip = IpUtils.getIpAddr(request);
        keyBuilder.append(ip).append(":");

        // 用户信息
        if (annotation.includeUser()) {
            keyBuilder.append(SecurityUtils.getUsername()).append(":");
        }

        // 方法签名
        keyBuilder.append(getMethodSign(method, args));

        return keyBuilder.toString();
    }

    /**
     * 生成方法签名：采用SHA-256算法
     */
    private String getMethodSign(Method method, Object... args) {
        StringBuilder sb = new StringBuilder();
        sb.append(method.getDeclaringClass().getName())
                .append("#")
                .append(method.getName());

        // 添加参数
        for (Object arg : args) {
            sb.append("#").append(toString(arg));
        }

        return DigestUtil.sha256Hex(sb.toString());
    }

    /**
     * 对象转字符串
     */
    private String toString(Object arg) {
        if (Objects.isNull(arg)) {
            return "null";
        }
        if (arg instanceof Number) {
            return arg.toString();
        }
        try {
            return JSONUtil.toJsonStr(arg);
        } catch (Exception e) {
            return arg.toString();
        }
    }
}
