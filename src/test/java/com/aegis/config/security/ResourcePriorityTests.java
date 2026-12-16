package com.aegis.config.security;

import com.aegis.common.constant.CommonConstants;
import com.aegis.config.security.handler.MyFilterInvocationSecurityMetadataSource;
import com.aegis.modules.resource.domain.entity.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.FilterInvocation;

import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * 白名单和资源匹配优先级测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class ResourcePriorityTests {

    private final MyFilterInvocationSecurityMetadataSource source =
            spy(new MyFilterInvocationSecurityMetadataSource(null, null, null));

    @Test
    void prioritiesAreIndependentOfRowOrder() {
        doReturn(Collections.emptyList()).when(source).loadDataSourceAllWhitelist();
        Resource broad = rule("/demo/**", "GET", "broad");
        Resource narrow = rule("/demo/*", "GET", "narrow");
        Resource exact = rule("/demo/list", "ALL", "exact");
        Resource method = rule("/demo/list", "GET", "method");
        doReturn(Arrays.asList(broad, narrow, exact, method)).when(source).loadDataSourceAllResource();
        assertThat(required("GET", "/demo/list")).isEqualTo("method");
        assertThat(required("POST", "/demo/list")).isEqualTo("exact");
        assertThat(required("GET", "/demo/one")).isEqualTo("narrow");
        assertThat(required("GET", "/other")).isEqualTo(CommonConstants.NONE);
        doReturn(true).when(source).isWhitelisted("/demo/list", "GET");
        assertThat(source.getAttributes(request("GET", "/demo/list"))).isNull();
    }

    private Resource rule(String path, String method, String code) {
        Resource rule = new Resource();
        rule.setRequestUri(path);
        rule.setRequestMethod(method);
        rule.setPermCode(code);
        return rule;
    }

    private String required(String method, String uri) {
        return source.getAttributes(request(method, uri)).iterator().next().getAttribute();
    }

    private FilterInvocation request(String method, String uri) {
        return new FilterInvocation(new MockHttpServletRequest(method, uri), new MockHttpServletResponse(),
                (request, response) -> {});
    }
}
