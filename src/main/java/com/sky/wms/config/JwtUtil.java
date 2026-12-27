package com.sky.wms.config;

import com.sky.wms.common.BizException;
import com.sky.wms.common.CurrentUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 本地 JWT 签发/解析（HS256），claims 带 userId/displayName/role。
 * 密钥为空拒绝启动（demo profile 在 application-demo.yml 给演示密钥）。
 */
@Component
public class JwtUtil {
    private final WmsProperties properties;
    public JwtUtil(WmsProperties properties) { this.properties = properties; }

    @PostConstruct
    public void checkSecret() {
        String secret = properties.getJwt().getSecret();
        if (secret == null || secret.trim().length() < 16) {
            throw new IllegalStateException("WMS_JWT_SECRET 未设置或过短（至少16字符），拒绝启动");
        }
    }
    public String createToken(CurrentUser user) {
        long now = System.currentTimeMillis();
        return Jwts.builder().setSubject(user.getUsername())
                .claim("userId", user.getUserId())
                .claim("displayName", user.getDisplayName())
                .claim("role", user.getRole())
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + properties.getJwt().getTtlMillis()))
                .signWith(SignatureAlgorithm.HS256,
                        properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8))
                .compact();
    }
    public CurrentUser parseToken(String token) {
        try {
            Claims c = Jwts.parser()
                    .setSigningKey(properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8))
                    .parseClaimsJws(token).getBody();
            Number uid = c.get("userId", Number.class);
            String role = c.get("role", String.class);
            if (role == null || role.trim().isEmpty()) {
                throw new BizException("登录已过期或凭证无效，请重新登录");
            }
            return new CurrentUser(uid == null ? null : uid.longValue(), c.getSubject(),
                    c.get("displayName", String.class), role);
        } catch (BizException e) { throw e; }
        catch (RuntimeException e) { throw new BizException("登录已过期或凭证无效，请重新登录"); }
    }
}
