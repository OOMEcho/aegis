package com.aegis.config.security.customize;

import cn.hutool.core.util.StrUtil;
import com.aegis.common.constant.CommonConstants;
import com.aegis.common.result.ResultCodeEnum;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.utils.ResponseUtils;
import com.aegis.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Token认证过滤器
 *
 * @author xuesong.lei
 * @since 2025-09-02
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenAuthFilter extends OncePerRequestFilter {

    private final TokenService tokenService;

    private final UserMapper userMapper;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (request.getRequestURI().startsWith("/profile/refreshToken")) {
            filterChain.doFilter(request, response);
            return;
        }

        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StrUtil.isEmpty(header) || !header.startsWith(CommonConstants.TOKEN_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        final String token = header.substring(CommonConstants.TOKEN_PREFIX.length()).trim();
        try {
            // 单次 Redis 查询获取 session
            Authentication authentication = tokenService.getAuthentication(token);
            if (authentication == null) {
                ResponseUtils.writeError(response, ResultCodeEnum.LOGIN_EXPIRE);
                return;
            }

            // 验证是否为用户当前有效的 token（单设备登录控制）
            String username = authentication.getName();
            if (!tokenService.validateAccessToken(token, username)) {
                ResponseUtils.writeError(response, ResultCodeEnum.NOT_LOGGED_IN);
                return;
            }

            // 会话用于识别用户，接口权限和账号状态读取当前数据库记录
            User user = userMapper.loadSessionUser(username);
            if (user == null || !CommonConstants.NORMAL_STATUS.equals(user.getStatus())) {
                ResponseUtils.writeError(response, ResultCodeEnum.NOT_LOGGED_IN);
                return;
            }

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(username, null,
                    new SecurityUser(user).getAuthorities()));
            SecurityContextHolder.setContext(context);
        } catch (Exception e) {
            log.error("读取会话或账号权限失败", e);
            ResponseUtils.writeError(response, ResultCodeEnum.NOT_LOGGED_IN);
            return;
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
            SecurityUtils.clearCurrentUser();
        }
    }
}
