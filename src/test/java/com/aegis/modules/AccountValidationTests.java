package com.aegis.modules;

import com.aegis.common.domain.dto.StatusDTO;
import com.aegis.common.validator.ValidGroup;
import com.aegis.modules.common.domain.dto.UserUpdateDTO;
import com.aegis.modules.user.domain.dto.UserDTO;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用户信息及密码校验分组测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class AccountValidationTests {

    private final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final Validator validator = factory.getValidator();

    @AfterEach
    void closeFactory() {
        factory.close();
    }

    @Test
    void statusChangeRequiresTargetAndVersion() {
        StatusDTO dto = new StatusDTO();
        assertThat(validator.validate(dto)).extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder("status", "version");
        dto.setVersion(1);
        dto.setStatus("2");
        assertThat(validator.validate(dto)).isNotEmpty();
        dto.setStatus("0");
        assertThat(validator.validate(dto)).isEmpty();
        dto.setStatus("1");
        assertThat(validator.validate(dto)).isEmpty();
    }

    @Test
    void adminFormRequiresDepartmentEmailAndEditVersion() {
        UserDTO dto = new UserDTO();
        dto.setUsername("abcdefghijklmnopqrst");
        dto.setNickname("测试");
        assertThat(validator.validate(dto, ValidGroup.Create.class))
                .extracting(v -> v.getPropertyPath().toString()).contains("deptId", "email");
        dto.setEmail("long.address+user@example-company.test");
        dto.setDeptId(2L);
        assertThat(validator.validate(dto, ValidGroup.Create.class)).isEmpty();
        dto.setId(9L);
        assertThat(validator.validate(dto, ValidGroup.Update.class))
                .extracting(v -> v.getPropertyPath().toString()).containsExactly("version");
        dto.setVersion(1);
        assertThat(validator.validate(dto, ValidGroup.Update.class)).isEmpty();
    }

    @Test
    void profileAndPasswordHaveSeparateValidation() {
        UserUpdateDTO dto = new UserUpdateDTO();
        dto.setNickname("测试");
        dto.setEmail("demo@example.org");
        dto.setVersion(1);
        assertThat(validator.validate(dto, UserUpdateDTO.Profile.class)).isEmpty();
        assertThat(validator.validate(dto)).isNotEmpty();
    }
}
