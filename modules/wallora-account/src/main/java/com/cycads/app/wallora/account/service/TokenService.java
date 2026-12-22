package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;

/**
 * JWT 签发与校验（HS256，Nimbus JOSE+JWT）。
 *
 * <p>仅保留 {@code iss / sub / role / typ / iat / exp}：{@code sub} 以 {@code u:} 表示账号、
 * {@code g:} 表示游客；{@code typ} 区分 access / refresh。无状态令牌不可单条撤销，有效期由配置控制。
 */
@Slf4j
@Service
public class TokenService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private static final int MIN_HS256_KEY_BYTES = 32;
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TYPE = "typ";

    /** 校验通过后的令牌声明。 */
    public record TokenClaims(
            String subject,
            Long userId,
            String deviceFp,
            String role,
            String type,
            Instant expiresAt
    ) {
        public AuthPrincipal toPrincipal() {
            return new AuthPrincipal(userId, deviceFp, role);
        }
    }

    private final AuthProperties properties;
    private final Clock clock;
    private final MACSigner signer;
    private final MACVerifier verifier;

    @Autowired
    public TokenService(AuthProperties properties) {
        this(properties, Clock.systemUTC());
    }

    /** 测试用：固定时钟以验证过期边界。 */
    TokenService(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
        byte[] key = signingKey(properties.secret());
        try {
            this.signer = new MACSigner(key);
            this.verifier = new MACVerifier(key);
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT 签名密钥初始化失败", e);
        }
    }

    public String issueAccessToken(AuthPrincipal principal) {
        String subject = principal.userId() != null
                ? "u:" + principal.userId() : "g:" + principal.deviceFp();
        long ttl = principal.isGuest() ? properties.guestTtlSeconds() : properties.accessTtlSeconds();
        return sign(subject, principal.role(), TYPE_ACCESS, ttl);
    }

    public String issueRefreshToken(Long userId, String role) {
        return sign("u:" + userId, role, TYPE_REFRESH, properties.refreshTtlSeconds());
    }

    /**
     * 解析并校验令牌（算法、签名、签发方、类型、有效期、sub）。
     *
     * @param expectedType {@link #TYPE_ACCESS} 或 {@link #TYPE_REFRESH}
     * @throws InvalidTokenException 格式错误、签名不符、类型不符、签发方不符或已过期
     */
    public TokenClaims parse(String token, String expectedType) {
        SignedJWT jwt = parseSignedJwt(token);
        verifySignature(jwt);
        JWTClaimsSet payload = readClaims(jwt);
        Instant expiresAt = requireValidClaims(payload, expectedType);
        String subject = payload.getSubject();
        String role = textClaim(payload, CLAIM_ROLE);
        if (subject == null || role == null) {
            throw new InvalidTokenException("令牌缺少 sub 或 role");
        }
        TokenClaims result = claims(subject, role, textClaim(payload, CLAIM_TYPE), expiresAt);
        if (log.isTraceEnabled()) {
            log.trace("令牌校验通过: userId={} deviceFp={} role={} type={} exp={}",
                    result.userId(), result.deviceFp(), result.role(), result.type(), result.expiresAt());
        }
        return result;
    }

    private static SignedJWT parseSignedJwt(String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException("令牌为空");
        }
        try {
            return SignedJWT.parse(token.trim());
        } catch (ParseException e) {
            throw new InvalidTokenException("令牌格式错误");
        }
    }

    private void verifySignature(SignedJWT jwt) {
        if (!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm())) {
            throw new InvalidTokenException("不支持的签名算法");
        }
        try {
            if (!jwt.verify(verifier)) {
                throw new InvalidTokenException("令牌签名不匹配");
            }
        } catch (JOSEException e) {
            throw new InvalidTokenException("令牌签名校验失败");
        }
    }

    private static JWTClaimsSet readClaims(SignedJWT jwt) {
        try {
            return jwt.getJWTClaimsSet();
        } catch (ParseException e) {
            throw new InvalidTokenException("令牌载荷不是合法 JSON");
        }
    }

    private Instant requireValidClaims(JWTClaimsSet payload, String expectedType) {
        if (!properties.issuer().equals(payload.getIssuer())) {
            throw new InvalidTokenException("令牌签发方不匹配");
        }
        if (!expectedType.equals(textClaim(payload, CLAIM_TYPE))) {
            throw new InvalidTokenException("令牌类型不匹配: 期望 " + expectedType);
        }
        Date expiration = payload.getExpirationTime();
        if (expiration == null) {
            throw new InvalidTokenException("令牌缺少 exp");
        }
        if (!expiration.toInstant().isAfter(clock.instant())) {
            throw new InvalidTokenException("令牌已过期");
        }
        return expiration.toInstant();
    }

    private static TokenClaims claims(String subject, String role, String type, Instant expiresAt) {
        if (subject.startsWith("u:")) {
            try {
                return new TokenClaims(subject, Long.parseLong(subject.substring(2)), null, role, type, expiresAt);
            } catch (NumberFormatException e) {
                throw new InvalidTokenException("令牌 sub 非法");
            }
        }
        if (subject.startsWith("g:") && subject.length() > 2) {
            return new TokenClaims(subject, null, subject.substring(2), role, type, expiresAt);
        }
        throw new InvalidTokenException("令牌 sub 非法");
    }

    private String sign(String subject, String role, String type, long ttlSeconds) {
        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(ttlSeconds);
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(properties.issuer())
                .subject(subject)
                .claim(CLAIM_ROLE, role)
                .claim(CLAIM_TYPE, type)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("令牌签名失败", e);
        }
        log.trace("签发令牌: subject={} role={} type={} ttl={}s exp={}", subject, role, type, ttlSeconds, expiresAt);
        return jwt.serialize();
    }

    private static String textClaim(JWTClaimsSet claims, String name) {
        try {
            return claims.getStringClaim(name);
        } catch (ParseException e) {
            throw new InvalidTokenException("令牌声明非法: " + name);
        }
    }

    /** ≥32 字节直接用原密钥（保持已签发令牌可验）；过短（本地占位值）用 SHA-256 派生 32 字节。 */
    private static byte[] signingKey(String secret) {
        byte[] raw = secret.getBytes(StandardCharsets.UTF_8);
        if (raw.length >= MIN_HS256_KEY_BYTES) {
            return raw;
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(raw);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
