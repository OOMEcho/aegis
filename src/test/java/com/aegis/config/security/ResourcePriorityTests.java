package com.aegis.config.security;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.exception.PermissionDeniedException;
import com.aegis.config.security.customize.SecurityMetadataService;
import com.aegis.config.security.handler.MyAuthorizationManager;
import com.aegis.modules.resource.domain.entity.Resource;
import com.aegis.modules.whitelist.domain.entity.Whitelist;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

/**
 * 白名单和资源匹配优先级测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class ResourcePriorityTests {

    private final SecurityMetadataService source =
            spy(new SecurityMetadataService(null, null, null));

    @Test
    void prioritiesAreIndependentOfRowOrder() {
        doReturn(List.of()).when(source).loadDataSourceAllWhitelist();
        Resource broad = rule("/demo/**", "GET", "broad");
        Resource narrow = rule("/demo/*", "GET", "narrow");
        Resource exact = rule("/demo/list", "ALL", "exact");
        Resource method = rule("/demo/list", "GET", "method");
        doReturn(List.of(broad, narrow, exact, method)).when(source).loadDataSourceAllResource();
        assertThat(required("GET", "/demo/list")).isEqualTo("method");
        assertThat(required("POST", "/demo/list")).isEqualTo("exact");
        assertThat(required("GET", "/demo/one")).isEqualTo("narrow");
        assertThat(required("GET", "/other")).isEqualTo(CommonConstants.NONE);
        Whitelist whitelist = new Whitelist();
        whitelist.setRequestUri("/demo/**");
        whitelist.setRequestMethod("GET");
        doReturn(List.of(whitelist)).when(source).loadDataSourceAllWhitelist();
        assertThat(source.getRequiredPermissions("/demo/list", "GET")).isNull();
        assertThat(required("POST", "/demo/list")).isEqualTo("exact");
    }

    @Test
    void publicRouteWinsButUnboundRouteStillRequiresLogin() throws Exception {
        Whitelist whitelist = new Whitelist();
        whitelist.setRequestUri("/public");
        whitelist.setRequestMethod("ALL");
        doReturn(List.of(whitelist)).when(source).loadDataSourceAllWhitelist();
        doReturn(List.of(rule("/public", "GET", "read"))).when(source).loadDataSourceAllResource();

        var manager = new MyAuthorizationManager(source);
        var filter = new AuthorizationFilter((auth, request) ->
                manager.check(auth, new RequestAuthorizationContext(request)));
        var response = new MockHttpServletResponse();
        SecurityContextHolder.clearContext();
        filter.doFilter(new MockHttpServletRequest("GET", "/public"), response,
                (req, res) -> res.setContentType("text/plain"));
        assertThat(response.getContentType()).isEqualTo("text/plain");
        var unbound = new MockHttpServletRequest("GET", "/other");
        assertThatThrownBy(() -> filter.doFilter(unbound, response, (req, res) -> {}))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        var user = UsernamePasswordAuthenticationToken.authenticated("user", null, List.of());
        assertThat(manager.check(() -> user, new RequestAuthorizationContext(unbound)).isGranted()).isTrue();
    }

    @Test
    void restrictedRouteRequiresTheMatchingPermission() {
        doReturn(List.of()).when(source).loadDataSourceAllWhitelist();
        doReturn(List.of(rule("/demo/**", "ALL", "general"), rule("/demo/list", "GET", "read")))
                .when(source).loadDataSourceAllResource();
        var manager = new MyAuthorizationManager(source);
        var context = new RequestAuthorizationContext(new MockHttpServletRequest("GET", "/demo/list"));
        var general = UsernamePasswordAuthenticationToken.authenticated("user", null,
                List.of(new SimpleGrantedAuthority("general")));
        var reader = UsernamePasswordAuthenticationToken.authenticated("reader", null,
                List.of(new SimpleGrantedAuthority("read")));
        assertThatThrownBy(() -> manager.check(() -> general, context)).isInstanceOf(PermissionDeniedException.class);
        assertThat(manager.check(() -> reader, context).isGranted()).isTrue();
    }

    private Resource rule(String path, String method, String code) {
        Resource rule = new Resource();
        rule.setRequestUri(path);
        rule.setRequestMethod(method);
        rule.setPermCode(code);
        return rule;
    }

    private String required(String method, String uri) {
        return source.getRequiredPermissions(uri, method).iterator().next();
    }
}
