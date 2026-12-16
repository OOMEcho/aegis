package com.aegis.modules;

import com.aegis.common.validator.ValidGroup;
import com.aegis.modules.common.domain.dto.UserUpdateDTO;
import com.aegis.modules.user.domain.dto.UserDTO;
import org.junit.jupiter.api.Test;

import javax.validation.Validation;
import javax.validation.Validator;

import static org.assertj.core.api.Assertions.assertThat;

class AccountValidationTests {
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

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
