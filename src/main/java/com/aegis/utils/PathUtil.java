package com.aegis.utils;

import com.aegis.common.constant.FileConstants;
import com.aegis.common.exception.BusinessException;

import java.util.regex.Pattern;

/**
 * 路径工具类
 *
 * @author xuesong.lei
 * @since 2026-01-23
 */
public final class PathUtil {

    private PathUtil() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    // 单个 * 只能占据一个完整路径段，** 仅允许出现在末尾。
    private static final String SEGMENT = "[a-zA-Z0-9_-]+(?:\\.[a-zA-Z0-9_-]+)*";
    private static final Pattern VALID_PATH_PATTERN = Pattern.compile(
            "^/" + SEGMENT + "(?:/(?:" + SEGMENT + "|\\*))*(?:/\\*\\*)?$");

    /**
     * 校验并规范化资源路径
     *
     * @param path 用户输入的路径
     * @return 规范化后的路径
     */
    public static String validateAndNormalize(String path) {
        // 去掉首尾空格，合并连续斜杠
        path = path.trim().replaceAll("/+", FileConstants.SEPARATOR);

        // 保证以 / 开头
        if (!path.startsWith(FileConstants.SEPARATOR)) {
            path = FileConstants.SEPARATOR + path;
        }

        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }

        // 禁止全路径通配符 /* 或 /** 或 /*** 等
        if (path.matches("/\\*+")) {
            throw new BusinessException("禁止使用全路径通配符");
        }

        // 校验合法字符和合法前缀通配符
        if (!VALID_PATH_PATTERN.matcher(path).matches()) {
            throw new BusinessException("路径包含非法字符或通配符位置不正确");
        }

        return path;
    }
}
