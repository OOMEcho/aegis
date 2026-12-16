package com.aegis.modules;

import com.aegis.common.exception.BusinessException;
import com.aegis.modules.menu.domain.dto.MenuDTO;
import com.aegis.modules.menu.domain.entity.Menu;
import com.aegis.modules.menu.mapper.MenuMapper;
import com.aegis.modules.menu.service.MenuConvert;
import com.aegis.modules.menu.service.impl.MenuServiceImpl;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 菜单路由路径校验测试
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
class MenuValidationTests {

    @Test
    void invalidPathDoesNotCreateMenu() {
        MenuMapper mapper = mock(MenuMapper.class);
        MenuConvert convert = mock(MenuConvert.class);
        MenuDTO dto = new MenuDTO();
        Menu menu = new Menu();
        menu.setMenuType("M");
        menu.setPath("/system//user");
        menu.setParentId(0L);
        when(convert.toMenu(dto)).thenReturn(menu);
        MenuServiceImpl service = new MenuServiceImpl(mapper, null, convert);
        assertThatThrownBy(() -> service.add(dto)).isInstanceOf(BusinessException.class)
                .hasMessageContaining("菜单路径格式错误");
        verify(mapper, never()).insert(menu);
    }
}
