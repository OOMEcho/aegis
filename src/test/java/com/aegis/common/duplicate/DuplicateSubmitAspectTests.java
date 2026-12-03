package com.aegis.common.duplicate;

import java.lang.reflect.Method;
import com.aegis.common.exception.BusinessException;
import com.aegis.utils.RedisUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 防重复提交标记及业务异常回归测试
 */
class DuplicateSubmitAspectTests {

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void systemFailureDoesNotRunTargetAgain() throws Throwable {
        RedisUtils redis = mock(RedisUtils.class);
        when(redis.tryLock(anyString(), anyString(), anyLong(), any())).thenReturn(true);
        ProceedingJoinPoint target = target();
        IllegalStateException failure = new IllegalStateException("保存失败");
        when(target.proceed()).thenThrow(failure);

        assertThatThrownBy(() -> new DuplicateSubmitAspect(redis).around(target)).isSameAs(failure);
        verify(target, times(1)).proceed();
        verify(redis).unlock(anyString(), anyString());
    }

    @Test
    void duplicateRequestDoesNotRunTarget() throws Throwable {
        ProceedingJoinPoint target = target();
        assertThatThrownBy(() -> new DuplicateSubmitAspect(mock(RedisUtils.class)).around(target))
                .isInstanceOf(BusinessException.class);
        verify(target, never()).proceed();
    }

    private ProceedingJoinPoint target() throws NoSuchMethodException {
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(new MockHttpServletRequest("POST", "/save")));
        Method method = MethodFixture.class.getDeclaredMethod("save");
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(method);
        ProceedingJoinPoint target = mock(ProceedingJoinPoint.class);
        when(target.getSignature()).thenReturn(signature);
        when(target.getArgs()).thenReturn(new Object[0]);
        return target;
    }

    private static class MethodFixture {
        @PreventDuplicateSubmit
        void save() {
        }
    }
}
