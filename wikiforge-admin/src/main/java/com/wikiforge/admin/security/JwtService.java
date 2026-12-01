package com.wikiforge.admin.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Date;

/**
 * JWT 签发与校验（HMAC-SHA256，对称密钥）。
 * 密钥从 JWT_SECRET 环境变量来——默认值仅供本地开发，生产必须换。
 */
@Service
public class JwtService {

    private final javax.crypto.SecretKey key;
    private final long ttlMillis;

    public JwtService(@Value("${jwt.secret:wikiforge-dev-secret-change-me-32bytes!!}") String secret,
                      @Value("${jwt.ttl-hours:12}") long ttlHours) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttlMillis = ttlHours * 3600_000L;
    }

    /** 签发：sub=用户名，roles=角色列表 */
    public String generate(String username, Collection<String> roles) {
        Date now = new Date();
        return Jwts.builder()
                .setSubject(username)
                .claim("roles", roles)
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + ttlMillis))
                .signWith(key)
                .compact();
    }

    /** 校验并解析（过期/篡改会抛异常——调用方按"未认证"处理） */
    public Claims parse(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build()
                .parseClaimsJws(token).getBody();
    }
}
