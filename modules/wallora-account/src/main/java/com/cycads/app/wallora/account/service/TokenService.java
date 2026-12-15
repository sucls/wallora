package com.cycads.app.wallora.account.service;

import com.cycads.app.wallora.account.security.AuthPrincipal;
import com.cycads.app.wallora.account.security.InvalidTokenException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;

/**
 * JWT 签发与校验（HS256，无状态，不依赖外部 JWT 库）。
 *
 * <p>令牌只含必要声明：{@code iss / sub / role / typ / iat / exp}。
 * {@code sub} 约定：{@code u:<userId>} 表示账号（含管理员），{@code g:<deviceFp>} 表示游客；
 * {@code typ} 区分 access（业务请求）与 refresh（仅用于换新令牌，不能直接访问业务接口）。
 *
 * <p>无状态意味着**签发后无法单条撤销**：access 短有效（默认 2h）、refresh 长有效（默认 30d）；
 * 注销账号/停用后 refresh 会因账号不可用而失败，已签发的 access 最迟在 TTL 后失效。
 * 这是首版单机部署的明确取舍，若后续需要即时踢下线，再引入 Redis 令牌版本号。
 */
@Service
public class TokenService {

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private static final String HEADER_JSON = "{\"alg\":\"HS256\",\"typ\":\"JWT\"}";
    private static final String ALG = "HmacSHA256";
    private static final Base64.Encoder B64_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DECODER = Base64.getUrlDecoder();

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
    private final ObjectMapper mapper = new ObjectMapper();

    @Autowired
    public TokenService(AuthProperties properties) {
        this(properties, Clock.systemUTC());
    }

    /** 测试用：固定时钟以验证过期边界。 */
    TokenService(AuthProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public String issueAccessToken(AuthPrincipal principal) {
        long ttl = principal.isGuest() ? properties.guestTtlSeconds() : properties.accessTtlSeconds();
        String subject = principal.userId() != null
                ? "u:" + principal.userId() : "g:" + principal.deviceFp();
        return sign(subject, principal.role(), TYPE_ACCESS, ttl);
    }

    public String issueRefreshToken(Long userId, String role) {
        return sign("u:" + userId, role, TYPE_REFRESH, properties.refreshTtlSeconds());
    }

    /**
     * 解析并校验令牌。
     *
     * @param expectedType {@link #TYPE_ACCESS} 或 {@link #TYPE_REFRESH}
     * @throws InvalidTokenException 格式错误、签名不符、类型不符、签发方不符或已过期
     */
    public TokenClaims parse(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new InvalidTokenException("令牌为空");
        }
        String[] parts = token.trim().split("\\.");
        if (parts.length != 3) {
            throw new InvalidTokenException("令牌格式错误");
        }
        byte[] signature = decode(parts[2]);
        byte[] expected = hmac(parts[0] + "." + parts[1]);
        if (!MessageDigest.isEqual(signature, expected)) {
            throw new InvalidTokenException("令牌签名不匹配");
        }
        JsonNode header = readJson(decode(parts[0]), "令牌头");
        if (!"HS256".equals(text(header, "alg"))) {
            throw new InvalidTokenException("不支持的签名算法");
        }
        JsonNode payload = readJson(decode(parts[1]), "令牌载荷");
        if (!properties.issuer().equals(text(payload, "iss"))) {
            throw new InvalidTokenException("令牌签发方不匹配");
        }
        String type = text(payload, "typ");
        if (!expectedType.equals(type)) {
            throw new InvalidTokenException("令牌类型不匹配: 期望 " + expectedType);
        }
        long expiresAt = payload.path("exp").asLong(0L);
        Instant expiry = Instant.ofEpochSecond(expiresAt);
        if (!expiry.isAfter(clock.instant())) {
            throw new InvalidTokenException("令牌已过期");
        }
        String subject = text(payload, "sub");
        String role = text(payload, "role");
        if (subject == null || role == null) {
            throw new InvalidTokenException("令牌缺少 sub 或 role");
        }
        return claims(subject, role, type, expiry);
    }

    private TokenClaims claims(String subject, String role, String type, Instant expiresAt) {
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
        ObjectNode payload = mapper.createObjectNode();
        payload.put("iss", properties.issuer());
        payload.put("sub", subject);
        payload.put("role", role);
        payload.put("typ", type);
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", expiresAt.getEpochSecond());
        String signingInput = encode(HEADER_JSON.getBytes(StandardCharsets.UTF_8))
                + "." + encode(writeJson(payload));
        return signingInput + "." + encode(hmac(signingInput));
    }

    private byte[] hmac(String signingInput) {
        try {
            Mac mac = Mac.getInstance(ALG);
            mac.init(new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), ALG));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC 初始化失败", e);
        }
    }

    private byte[] writeJson(ObjectNode payload) {
        try {
            return mapper.writeValueAsBytes(payload);
        } catch (Exception e) {
            throw new IllegalStateException("令牌序列化失败", e);
        }
    }

    private JsonNode readJson(byte[] json, String label) {
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            throw new InvalidTokenException(label + "不是合法 JSON");
        }
    }

    private static byte[] decode(String part) {
        try {
            return B64_DECODER.decode(part);
        } catch (IllegalArgumentException e) {
            throw new InvalidTokenException("令牌编码非法");
        }
    }

    private static String encode(byte[] bytes) {
        return B64_ENCODER.encodeToString(bytes);
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull() || !value.isTextual()) {
            return null;
        }
        return value.asText();
    }
}
