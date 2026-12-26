package com.mi.goffer.service.impl;

import com.mi.goffer.common.config.JwtConfig;
import com.mi.goffer.common.context.AdminSession;
import com.mi.goffer.common.convention.errorcode.BaseErrorCode;
import com.mi.goffer.common.convention.exception.ClientException;
import com.mi.goffer.dto.req.AdminLoginReqDTO;
import com.mi.goffer.dto.resp.AdminLoginRespDTO;
import com.mi.goffer.service.AdminAuthService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.PropertySource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

/**
 * @Author: TwentyfiveBTea
 * @Date: 2026/12/20
 * @Description: 本地演示管理员凭证校验、登录限制与会话管理
 */
@Service
@PropertySource(value = "file:${user.home}/.goffer/admin.properties", ignoreResourceNotFound = true)
public class AdminAuthServiceImpl implements AdminAuthService {

    private static final String USERNAME = "admin";
    private static final String ISSUER = "goffer-admin";
    private static final String SESSION_PREFIX = "admin:session:";
    private static final String FAILURE_KEY = "admin:login:failures";
    private static final Duration SESSION_TTL = Duration.ofHours(24);

    /**
     * 单一固定账号共用计数。第五次失败开始锁定，锁定期间的请求不延长时限。
     */
    private static final DefaultRedisScript<Long> LOGIN_CHECK = new DefaultRedisScript<>("""
            local count = tonumber(redis.call('GET', KEYS[1]) or '0')
            if count >= 5 then return count end
            if ARGV[1] == 'true' then
                redis.call('DEL', KEYS[1])
                return 0
            end
            count = redis.call('INCR', KEYS[1])
            if count == 5 then redis.call('EXPIRE', KEYS[1], 900) end
            return count
            """, Long.class);

    private final String password;
    private final StringRedisTemplate redis;
    private final SecretKey signingKey;
    private final JwtParser parser;

    /**
     * 使用独立用途标识从已有密钥派生后台签名密钥，避免两端令牌互认。
     */
    public AdminAuthServiceImpl(StringRedisTemplate redis, JwtConfig config,
                                @Value("${goffer.admin.password:}") String password) throws GeneralSecurityException {
        this.redis = redis;
        this.password = password;
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(Keys.hmacShaKeyFor(config.getSecret().getBytes(StandardCharsets.UTF_8)));
        signingKey = Keys.hmacShaKeyFor(mac.doFinal(ISSUER.getBytes(StandardCharsets.UTF_8)));
        parser = Jwts.parser().verifyWith(signingKey).requireIssuer(ISSUER).requireSubject(USERNAME).build();
    }

    /**
     * 登录成功后创建独立会话，后续请求不续期。
     */
    @Override
    public AdminLoginRespDTO login(AdminLoginReqDTO reqDTO) {
        boolean matches = USERNAME.equals(reqDTO.getUsername()) && !password.isBlank() && password.equals(reqDTO.getPassword());
        Long failures = redis.execute(LOGIN_CHECK, List.of(FAILURE_KEY), Boolean.toString(matches));
        if (failures == null || failures >= 5) {
            throw new ClientException(BaseErrorCode.ADMIN_LOGIN_LOCKED);
        }
        if (!matches) {
            throw new ClientException(BaseErrorCode.ADMIN_PASSWORD_ERROR);
        }

        String sessionId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(USERNAME)
                .id(sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(SESSION_TTL)))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
        redis.opsForValue().set(SESSION_PREFIX + sessionId, USERNAME, SESSION_TTL);
        return AdminLoginRespDTO.builder().username(USERNAME).token(token).build();
    }

    /**
     * 仅接受签名有效且尚未注销的管理员令牌。
     */
    @Override
    public Optional<AdminSession> authenticate(String token) {
        Claims claims;
        try {
            claims = parser.parseSignedClaims(token).getPayload();
        } catch (JwtException | IllegalArgumentException ex) {
            return Optional.empty();
        }
        String sessionId = claims.getId();
        if (sessionId == null || claims.getExpiration() == null
                || !USERNAME.equals(redis.opsForValue().get(SESSION_PREFIX + sessionId))) {
            return Optional.empty();
        }
        return Optional.of(new AdminSession(USERNAME, sessionId, claims.getExpiration().getTime()));
    }

    /**
     * 删除本次登录的会话，其他浏览器不受影响。
     */
    @Override
    public void logout(AdminSession session) {
        redis.delete(SESSION_PREFIX + session.getSessionId());
    }
}
