package com.aegis.config.security;

import org.springframework.security.web.util.matcher.RegexRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import com.aegis.config.security.customize.TokenAuthFilter;
import com.aegis.config.security.customize.MultiLoginAuthenticationFilter;
import com.aegis.config.security.handler.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.FilterSecurityInterceptor;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

/**
 * SpringSecurity配置类
 *
 * @author xuesong.lei
 * @since 2025-08-25
 */
@Configuration
@RequiredArgsConstructor
public class SpringSecurityConfig {

    private final TokenAuthFilter tokenAuthFilter;

    private final MyAccessDeniedHandler myAccessDeniedHandler;

    private final MyAuthenticationEntryPoint myAuthenticationEntryPoint;

    private final MyAuthenticationFailureHandler myAuthenticationFailureHandler;

    private final MyAuthenticationSuccessHandler myAuthenticationSuccessHandler;

    private final MyLogoutSuccessHandler myLogoutSuccessHandler;

    private final MyFilterInvocationSecurityMetadataSource myFilterInvocationSecurityMetadataSource;

    private final MyAccessDecisionManager myAccessDecisionManager;

    private final LoginSecurityProperties loginSecurityProperties;

    private final CorsConfigurationSource corsConfigurationSource;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, AuthenticationManager authenticationManager) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))// 启用 CORS
                .anonymous(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions().sameOrigin()) // Swagger等页面可内嵌，其他页面禁止
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))// 禁用session
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(myAuthenticationEntryPoint)// 未登录处理
                        .accessDeniedHandler(myAccessDeniedHandler)// 无权限处理
                )
                .logout(logout -> logout.logoutRequestMatcher(new OrRequestMatcher(
                                new RegexRequestMatcher("/logout", "POST"),
                                request -> "POST".equals(request.getMethod())
                                        && "/profile/refreshToken/logout".equals(request.getServletPath())
                                        && "XMLHttpRequest".equals(request.getHeader("X-Requested-With"))))
                        .logoutSuccessHandler(myLogoutSuccessHandler))
                .addFilterBefore(tokenAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterAt(multiLoginAuthenticationFilter(authenticationManager), UsernamePasswordAuthenticationFilter.class)
                .addFilterAt(filterSecurityInterceptor(authenticationManager), FilterSecurityInterceptor.class)
                .build();
    }

    /**
     * 多种登录方式Filter
     */
    @Bean
    public MultiLoginAuthenticationFilter multiLoginAuthenticationFilter(AuthenticationManager authenticationManager) {
        MultiLoginAuthenticationFilter multiLoginAuthenticationFilter = new MultiLoginAuthenticationFilter(loginSecurityProperties);
        multiLoginAuthenticationFilter.setAuthenticationSuccessHandler(myAuthenticationSuccessHandler);
        multiLoginAuthenticationFilter.setAuthenticationFailureHandler(myAuthenticationFailureHandler);
        multiLoginAuthenticationFilter.setAuthenticationManager(authenticationManager);
        return multiLoginAuthenticationFilter;
    }

    /**
     * 自定义FilterSecurityInterceptor
     */
    @Bean
    public FilterSecurityInterceptor filterSecurityInterceptor(AuthenticationManager authenticationManager) {
        FilterSecurityInterceptor interceptor = new FilterSecurityInterceptor();
        interceptor.setSecurityMetadataSource(myFilterInvocationSecurityMetadataSource);
        interceptor.setAccessDecisionManager(myAccessDecisionManager);
        interceptor.setAuthenticationManager(authenticationManager);
        return interceptor;
    }

    /**
     * 使用自定义的UserDetailsService和密码加密器
     */
    @Bean
    public AuthenticationProvider authenticationProvider(UserDetailsService userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    /**
     * 密码加密
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * 认证管理器
     */
    @Bean
    public AuthenticationManager authenticationManager(List<AuthenticationProvider> providers) {
        return new ProviderManager(providers);
    }
}
