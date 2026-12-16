package com.aegis.config.security;

import com.aegis.common.exception.BusinessException;
import com.aegis.utils.PathUtil;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;

class PathTests {
    @Test
    void seedRulesAreEditable() throws Exception {
        String sql = new String(Files.readAllBytes(Paths.get("src/main/resources/script/data.sql")), "UTF-8");
        Matcher paths = Pattern.compile("'(?:ALL|GET|POST|PUT|DELETE)', *'(/[^']+)'").matcher(sql);
        int count = 0;
        while (paths.find()) {
            assertThat(PathUtil.validateAndNormalize(paths.group(1))).isEqualTo(paths.group(1));
            count++;
        }
        assertThat(count).isGreaterThan(70);
        assertThat(PathUtil.validateAndNormalize(" doc.html/ ")).isEqualTo("/doc.html");
        for (String path : new String[]{"/**", "/*", "/*/**", "/../doc", "/a/**/b", "/a/*b"}) {
            assertThatThrownBy(() -> PathUtil.validateAndNormalize(path)).isInstanceOf(BusinessException.class);
        }
    }
}
