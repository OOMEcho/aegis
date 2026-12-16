package com.aegis.config.security;

import com.aegis.config.security.customize.TokenAuthFilter;
import com.aegis.config.security.customize.TokenService;
import com.aegis.config.security.handler.MyFilterInvocationSecurityMetadataSource;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import javax.servlet.FilterChain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * 已有会话使用当前账号状态和权限的回归测试
 */
class TokenAuthFilterTests {

    private final TokenService tokens = mock(TokenService.class);
    private final UserMapper users = mock(UserMapper.class);
    private final MyFilterInvocationSecurityMetadataSource metadata = mock(MyFilterInvocationSecurityMetadataSource.class);
    private final TokenAuthFilter filter = new TokenAuthFilter(tokens, users, metadata);

    @Test
    void expiredTokenOnPublicRouteIsTreatedAsGuest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/doc.html");
        request.addHeader("Authorization", "Bearer expired");
        when(metadata.isWhitelisted("/doc.html", "GET")).thenReturn(true);
        FilterChain chain = mock(FilterChain.class);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void existingSessionUsesCurrentAuthorities() throws Exception {
        MockHttpServletRequest request = requestWithSession();
        User user = new User();
        user.setStatus("0");
        user.setPermCodeList(Collections.singletonList("system:user:list"));
        when(users.loadSessionUser("demo")).thenReturn(user);

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            assertThat(authentication.getAuthorities()).extracting("authority").containsExactly("system:user:list");
        });
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void disabledAccountCannotUseExistingAccessToken() throws Exception {
        MockHttpServletRequest request = requestWithSession();
        User user = new User();
        user.setStatus("1");
        when(users.loadSessionUser("demo")).thenReturn(user);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verifyNoInteractions(chain);
        assertThat(response.getContentAsString()).contains("406");
    }

    private MockHttpServletRequest requestWithSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/user/pageList");
        request.addHeader("Authorization", "Bearer access");
        when(tokens.getAuthentication("access")).thenReturn(new UsernamePasswordAuthenticationToken(
                "demo", null, Collections.singletonList(new SimpleGrantedAuthority("obsolete"))));
        when(tokens.validateAccessToken("access", "demo")).thenReturn(true);
        return request;
    }
}
