package com.cycads.app.wallora.storage.local;

import com.cycads.app.wallora.storage.StorageProperties;
import com.cycads.app.wallora.storage.StorageService;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/**
 * 本地磁盘实现。没有原生签名机制，因此用 {@code /files/{key}?exp=&sig=} 自建 HMAC 校验。
 *
 * <p>与 OSS 实现的语义对齐点：对外一律返回「有时效的可访问地址」，客户端不感知差异。
 * 注意本地签名只防 URL 外泄后被长期盗用，不防同机直连——真正的防盗链要等 OSS + CDN（方案 7.7）。
 */
@Service
public class LocalStorageService implements StorageService {

    private final Path root;
    private final byte[] secret;
    private final long defaultTtl;

    public LocalStorageService(StorageProperties properties) {
        this.root = Paths.get(properties.localRoot()).toAbsolutePath().normalize();
        this.secret = properties.signSecret().getBytes(StandardCharsets.UTF_8);
        this.defaultTtl = properties.defaultTtlSeconds();
    }

    @Override
    public String put(String key, byte[] bytes, String contentType) {
        try {
            Path target = resolve(key);
            Files.createDirectories(target.getParent());
            Files.write(target, bytes);
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("写入本地存储失败: " + key, e);
        }
    }

    @Override
    public String signedUrl(String key) {
        return signedUrl(key, defaultTtl);
    }

    @Override
    public String signedUrl(String key, long ttlSeconds) {
        long exp = Instant.now().getEpochSecond() + ttlSeconds;
        return "/files/" + key + "?exp=" + exp + "&sig=" + sign(key, exp);
    }

    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException("删除本地文件失败: " + key, e);
        }
    }

    @Override
    public boolean exists(String key) {
        return Files.exists(resolve(key));
    }

    @Override
    public String provider() {
        return "local";
    }

    @Override
    public boolean verifySignature(String key, long exp, String sig) {
        return verify(key, exp, sig);
    }

    @Override
    public byte[] read(String key) {
        try {
            return Files.readAllBytes(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException("读取本地文件失败: " + key, e);
        }
    }

    /** 校验签名与过期时间；供文件下发接口调用。 */
    public boolean verify(String key, long exp, String sig) {
        if (Instant.now().getEpochSecond() > exp) {
            return false;
        }
        return MessageDigest.isEqual(
                sign(key, exp).getBytes(StandardCharsets.UTF_8),
                sig.getBytes(StandardCharsets.UTF_8));
    }

    private String sign(String key, long exp) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] raw = mac.doFinal((key + "|" + exp).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw);
        } catch (Exception e) {
            throw new IllegalStateException("签名失败", e);
        }
    }

    /** 阻断路径穿越：key 归一化后必须仍在根目录下。 */
    private Path resolve(String key) {
        Path target = root.resolve(key).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("非法 key，越出存储根目录: " + key);
        }
        return target;
    }
}
