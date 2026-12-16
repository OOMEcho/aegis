package com.aegis.modules;

import com.aegis.common.exception.BusinessException;
import com.aegis.config.security.customize.TokenService;
import com.aegis.modules.common.domain.dto.UserUpdateDTO;
import com.aegis.modules.common.service.impl.ProfileServiceImpl;
import com.aegis.modules.file.domain.entity.FileMetadata;
import com.aegis.modules.file.service.FileService;
import com.aegis.modules.user.domain.entity.User;
import com.aegis.modules.user.mapper.UserMapper;
import com.aegis.utils.RsaUtils;
import com.aegis.utils.SecurityUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 个人资料并发更新测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class ProfileConcurrencyTests {

    private final UserMapper users = mock(UserMapper.class);
    private final FileService files = mock(FileService.class);
    private final TokenService tokens = mock(TokenService.class);
    private final ProfileServiceImpl profile = new ProfileServiceImpl(null, tokens, null, null, null,
            null, null, users, null, files, null, null, null, null);

    private User account() {
        User user = new User();
        user.setId(7L);
        user.setVersion(3);
        user.setPassword("encoded");
        return user;
    }

    @Test
    void staleAvatarDoesNotReportSuccess() {
        MockMultipartFile file = new MockMultipartFile("avatar", new byte[]{1});
        when(files.uploadFile(file, null)).thenReturn(new FileMetadata().setFilePath("avatar.png"));
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(account());
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            assertThatThrownBy(() -> profile.uploadUserAvatar(file))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("刷新");
            verify(users).updateById(argThat((User u) -> Integer.valueOf(3).equals(u.getVersion())));
        }
    }

    @Test
    void stalePasswordChangeDoesNotInvalidateSession() {
        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setOldPassword("old");
        dto.setPassword("new");
        dto.setConfirmPassword("new");
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class);
             MockedStatic<RsaUtils> rsa = mockStatic(RsaUtils.class)) {
            security.when(SecurityUtils::getCurrentUser).thenReturn(account());
            security.when(SecurityUtils::getUserId).thenReturn(7L);
            rsa.when(() -> RsaUtils.decryptByPrivateKey("old")).thenReturn("previous");
            rsa.when(() -> RsaUtils.decryptByPrivateKey("new")).thenReturn("replacement");
            security.when(() -> SecurityUtils.matchesPassword("previous", "encoded")).thenReturn(true);
            assertThatThrownBy(() -> profile.updatePassword(dto))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("刷新");
            verify(users).updateById(argThat((User u) -> Integer.valueOf(3).equals(u.getVersion())));
            verifyNoInteractions(tokens);
        }
    }
}
