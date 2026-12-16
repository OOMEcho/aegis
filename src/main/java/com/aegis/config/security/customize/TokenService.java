package com.aegis.config.security.customize;

import com.aegis.common.constant.RedisConstants;
import com.aegis.utils.RedisUtils;
import lombok.Data;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Opaque Token 服务，替代 JWT 实现
 *
 * @author xuesong.lei
 * @since 2025-08-31
 */
@Component
@RequiredArgsConstructor
public class TokenService {

    /**
     * 检查会话反向索引后，在同一次 Redis 执行中撤销或轮换 Token
     */
    private static final DefaultRedisScript<Long> UPDATE_SESSION = new DefaultRedisScript<>("local access = redis.call('GET', KEYS[1]) "
            + "local refresh = redis.call('GET', KEYS[2]) "
            + "if ARGV[1] == 'access' and access ~= ARGV[2] then return 0 end "
            + "if ARGV[1] == 'refresh' and refresh ~= ARGV[2] then return 0 end "
            + "if access then redis.call('DEL', ARGV[3] .. access) end "
            + "if refresh then redis.call('DEL', ARGV[4] .. refresh) end "
            + "if ARGV[5] == '' then "
            + "redis.call('DEL', KEYS[1], KEYS[2]) "
            + "else "
            + "redis.call('SET', ARGV[3] .. ARGV[5], ARGV[7], 'EX', ARGV[9]) "
            + "redis.call('SET', KEYS[1], ARGV[5], 'EX', ARGV[9]) "
            + "redis.call('SET', ARGV[4] .. ARGV[6], ARGV[8], 'EX', ARGV[10]) "
            + "redis.call('SET', KEYS[2], ARGV[6], 'EX', ARGV[10]) "
            + "end "
            + "return 1 ", Long.class);

    private final RedisUtils redisUtils;

    @Value("${token.access-expiration:900}")
    private long accessExpiration;

    /**
     * refresh token 过期时间（秒）
     */
    @Getter
    @Value("${token.refresh-expiration:604800}")
    private long refreshExpiration;

    @Data
    public static class TokenResponse {
        private String accessToken;
        private String refreshToken;

        public TokenResponse(String accessToken, String refreshToken) {
            this.accessToken = accessToken;
            this.refreshToken = refreshToken;
        }
    }

    /**
     * 根据认证信息生成双 Token 并存入 Redis
     */
    public TokenResponse createSession(Authentication authentication) {
        String username = authentication.getName();
        String authorities = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(","));
        return createSession(username, authorities);
    }

    /**
     * 根据用户名和权限字符串生成双 Token 并存入 Redis
     */
    public TokenResponse createSession(String username, String authorities) {
        return replaceSession(username, authorities, "", "");
    }

    /**
     * 仅允许当前 refresh token 轮换会话，并发请求中至多一个成功
     */
    public TokenResponse rotateSession(String username, String refreshToken, String authorities) {
        return replaceSession(username, authorities, "refresh", refreshToken);
    }

    private TokenResponse replaceSession(String username, String authorities, String check, String expected) {
        String accessToken = UUID.randomUUID().toString();
        String refreshToken = UUID.randomUUID().toString();
        boolean replaced = updateSession(username, check, expected, accessToken, refreshToken, authorities);
        return replaced ? new TokenResponse(accessToken, refreshToken) : null;
    }

    private boolean updateSession(String username, String check, String expected,
                                  String accessToken, String refreshToken, String authorities) {
        Long result = redisUtils.execute(UPDATE_SESSION,
                Arrays.asList(RedisConstants.USER_SESSION + username, RedisConstants.USER_REFRESH + username),
                check, expected, RedisConstants.SESSION, RedisConstants.REFRESH, accessToken, refreshToken,
                username + "|" + authorities, username, String.valueOf(accessExpiration), String.valueOf(refreshExpiration));
        return Long.valueOf(1).equals(result);
    }

    /**
     * 通过 access token 获取认证信息（单次 Redis 查询）
     */
    public Authentication getAuthentication(String accessToken) {
        String sessionValue = redisUtils.get(RedisConstants.SESSION + accessToken);
        if (sessionValue == null) {
            return null;
        }
        int separatorIndex = sessionValue.indexOf('|');
        if (separatorIndex < 0) {
            return null;
        }
        String username = sessionValue.substring(0, separatorIndex);
        String authoritiesStr = sessionValue.substring(separatorIndex + 1);
        List<GrantedAuthority> authorities = Arrays.stream(authoritiesStr.split(","))
                .filter(str -> !str.trim().isEmpty())
                .map(SimpleGrantedAuthority::new)
                .collect(Collectors.toList());
        return new UsernamePasswordAuthenticationToken(username, null, authorities);
    }

    /**
     * 验证 access token 是否属于该用户的当前 session（防止旧 token 复用）
     */
    public boolean validateAccessToken(String accessToken, String username) {
        String currentToken = redisUtils.get(RedisConstants.USER_SESSION + username);
        return accessToken.equals(currentToken);
    }

    /**
     * 验证 refresh token 是否有效
     */
    public String validateRefreshToken(String refreshToken) {
        return redisUtils.get(RedisConstants.REFRESH + refreshToken);
    }

    /**
     * 使用户的所有 Token 立即失效
     */
    public void invalidateSession(String username) {
        updateSession(username, "", "", "", "", "");
    }

    /**
     * 密码变更成功提交后，使现有会话失效
     */
    public void invalidateSessionAfterCommit(String username) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidateSession(username);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                invalidateSession(username);
            }
        });
    }

    /**
     * 仅注销 access token 所属的当前会话
     */
    public String invalidateByAccessToken(String accessToken) {
        Authentication authentication = getAuthentication(accessToken);
        if (authentication == null) {
            return null;
        }
        String username = authentication.getName();
        return updateSession(username, "access", accessToken, "", "", "") ? username : null;
    }

    /**
     * access token 过期后仍可通过 refresh token 注销当前会话
     */
    public void invalidateByRefreshToken(String refreshToken) {
        String username = validateRefreshToken(refreshToken);
        if (username != null) {
            updateSession(username, "refresh", refreshToken, "", "", "");
        }
    }

    /**
     * 批量查询当前页的在线用户
     *
     * @param usernames 用户名列表
     * @return 在线用户名集合
     */
    public Set<String> onlineUsers(List<String> usernames) {
        List<String> keys = usernames.stream().map(name -> RedisConstants.USER_SESSION + name)
                .collect(Collectors.toList());
        Set<String> online = new HashSet<>();
        if (!keys.isEmpty()) {
            List<String> sessions = redisUtils.multiGet(keys);
            for (int i = 0; i < usernames.size(); i++) {
                if (sessions.get(i) != null) {
                    online.add(usernames.get(i));
                }
            }
        }
        return online;
    }
}
