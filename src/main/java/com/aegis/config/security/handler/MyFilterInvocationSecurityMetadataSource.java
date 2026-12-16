package com.aegis.config.security.handler;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.constant.RedisConstants;
import com.aegis.common.event.DataChangeListener;
import com.aegis.modules.resource.domain.entity.Resource;
import com.aegis.modules.resource.mapper.ResourceMapper;
import com.aegis.modules.whitelist.domain.entity.Whitelist;
import com.aegis.modules.whitelist.mapper.WhitelistMapper;
import com.aegis.utils.RedisUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.ConfigAttribute;
import org.springframework.security.access.SecurityConfig;
import org.springframework.security.web.FilterInvocation;
import org.springframework.security.web.access.intercept.FilterInvocationSecurityMetadataSource;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletRequest;

/**
 * 该类的主要功能就是通过当前的请求地址，获取该地址需要的权限编码(perm_code)
 *
 * @author xuesong.lei
 * @since 2025-09-02
 */
@Component
@RequiredArgsConstructor
public class MyFilterInvocationSecurityMetadataSource implements FilterInvocationSecurityMetadataSource {

    private final ResourceMapper resourceMapper;

    private final WhitelistMapper whitelistMapper;

    private final RedisUtils redisUtils;

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();

    @PostConstruct
    public void init() {
        // 系统启动时预加载资源数据
        loadDataSourceAllResource();
        // 系统启动时预加载白名单数据
        loadDataSourceAllWhitelist();
    }

    /**
     * 加载所有的资源存入Redis中（使用分布式锁避免并发重复查询）
     * 资源变更事务提交后由 {@link DataChangeListener} 清除缓存，下次请求时重新加载
     */
    public List<Resource> loadDataSourceAllResource() {
        // 第一次检查（无锁）
        if (redisUtils.hasKey(RedisConstants.RESOURCES)) {
            return redisUtils.getList(RedisConstants.RESOURCES, Resource.class);
        }

        // 尝试获取锁
        String requestId = UUID.randomUUID().toString();
        try {
            if (redisUtils.tryLock(RedisConstants.RESOURCE_LOCK_KEY, requestId, 10, TimeUnit.SECONDS)) {
                try {
                    // 第二次检查（持有锁）
                    if (redisUtils.hasKey(RedisConstants.RESOURCES)) {
                        return redisUtils.getList(RedisConstants.RESOURCES, Resource.class);
                    }

                    // 确实没有缓存，从数据库加载
                    List<Resource> allResource = resourceMapper.getAllResource();
                    redisUtils.set(RedisConstants.RESOURCES, allResource, 1, TimeUnit.DAYS);
                    return allResource;
                } finally {
                    // 释放锁
                    redisUtils.unlock(RedisConstants.RESOURCE_LOCK_KEY, requestId);
                }
            } else {
                // 获取锁失败，等待一小段时间后重试读取缓存
                // 此时其他线程可能正在加载数据
                Thread.sleep(100);
                if (redisUtils.hasKey(RedisConstants.RESOURCES)) {
                    return redisUtils.getList(RedisConstants.RESOURCES, Resource.class);
                }
                // 如果还是没有，直接查数据库（降级方案）
                return resourceMapper.getAllResource();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // 异常情况直接查数据库
            return resourceMapper.getAllResource();
        }
    }

    /**
     * 加载所有的白名单存入Redis中（使用分布式锁避免并发重复查询）
     * 白名单变更事务提交后由 {@link DataChangeListener} 清除缓存，下次请求时重新加载
     */
    public List<Whitelist> loadDataSourceAllWhitelist() {
        // 第一次检查（无锁）
        if (redisUtils.hasKey(RedisConstants.WHITELIST)) {
            return redisUtils.getList(RedisConstants.WHITELIST, Whitelist.class);
        }

        // 尝试获取锁
        String requestId = UUID.randomUUID().toString();
        try {
            if (redisUtils.tryLock(RedisConstants.WHITELIST_LOCK_KEY, requestId, 10, TimeUnit.SECONDS)) {
                try {
                    // 第二次检查（持有锁）
                    if (redisUtils.hasKey(RedisConstants.WHITELIST)) {
                        return redisUtils.getList(RedisConstants.WHITELIST, Whitelist.class);
                    }

                    // 从数据库加载
                    LambdaQueryWrapper<Whitelist> queryWrapper = new LambdaQueryWrapper<>();
                    queryWrapper.eq(Whitelist::getStatus, CommonConstants.NORMAL_STATUS);
                    List<Whitelist> rules = whitelistMapper.selectList(queryWrapper);
                    redisUtils.set(RedisConstants.WHITELIST, rules, 1, TimeUnit.DAYS);
                    return rules;
                } finally {
                    // 释放锁
                    redisUtils.unlock(RedisConstants.WHITELIST_LOCK_KEY, requestId);
                }
            } else {
                // 获取锁失败，等待后重试
                Thread.sleep(100);
                if (redisUtils.hasKey(RedisConstants.WHITELIST)) {
                    return redisUtils.getList(RedisConstants.WHITELIST, Whitelist.class);
                }
                // 降级：直接查数据库
                LambdaQueryWrapper<Whitelist> queryWrapper = new LambdaQueryWrapper<>();
                queryWrapper.eq(Whitelist::getStatus, CommonConstants.NORMAL_STATUS);
                return whitelistMapper.selectList(queryWrapper);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LambdaQueryWrapper<Whitelist> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(Whitelist::getStatus, CommonConstants.NORMAL_STATUS);
            return whitelistMapper.selectList(queryWrapper);
        }
    }

    @Override
    public Collection<ConfigAttribute> getAttributes(Object object) throws IllegalArgumentException {
        HttpServletRequest request = ((FilterInvocation) object).getRequest();

        final String method = request.getMethod();

        // OPTIONS 请求全部放行
        if (HttpMethod.OPTIONS.matches(method)) {
            return null;
        }

        // 获取请求路径
        final String requestURI = request.getRequestURI();

        // 判断请求路径是否在白名单内,在白名单内直接放行
        if (isWhitelisted(requestURI, method)) {
            return null;// 白名单直接放行
        }

        // 从 t_resource 中匹配 (request_method + request_uri)，获取 perm_code
        Comparator<Resource> priority = Comparator
                .comparing(Resource::getRequestUri, antPathMatcher.getPatternComparator(requestURI))
                .thenComparing(rule -> CommonConstants.REQUEST_METHOD_ALL.equalsIgnoreCase(rule.getRequestMethod()))
                .thenComparing(Resource::getRequestUri);
        return loadDataSourceAllResource().stream()
                .filter(rule -> matchesRequestMethod(rule.getRequestMethod(), method)
                        && antPathMatcher.match(rule.getRequestUri(), requestURI))
                .min(priority)
                .map(rule -> SecurityConfig.createList(rule.getPermCode()))
                .orElseGet(() -> SecurityConfig.createList(CommonConstants.NONE));
    }

    @Override
    public Collection<ConfigAttribute> getAllConfigAttributes() {
        List<Resource> allResource = loadDataSourceAllResource();
        return allResource.stream()
                .map(Resource::getPermCode)
                .distinct()
                .map(SecurityConfig::new)
                .collect(Collectors.toList());
    }

    @Override
    public boolean supports(Class<?> clazz) {
        return FilterInvocation.class.isAssignableFrom(clazz);
    }

    /**
     * 判断当前请求是否命中白名单
     *
     * @param requestURI 请求路径
     * @param method 请求方式
     * @return 是否命中白名单
     */
    public boolean isWhitelisted(String requestURI, String method) {
        List<Whitelist> whitelists = loadDataSourceAllWhitelist();
        return whitelists.stream()
                .anyMatch(whitelist ->
                        matchesRequestMethod(whitelist.getRequestMethod(), method) &&
                                antPathMatcher.match(whitelist.getRequestUri(), requestURI));
    }

    /**
     * 匹配HTTP方法
     */
    private boolean matchesRequestMethod(String configuredMethod, String requestMethod) {
        return CommonConstants.REQUEST_METHOD_ALL.equalsIgnoreCase(configuredMethod) ||
                configuredMethod.equalsIgnoreCase(requestMethod);
    }
}
