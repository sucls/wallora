package com.cycads.app.wallora.storage.local;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.storage.StorageProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalStorageServiceTest {

    private static final Pattern SIG = Pattern.compile("exp=(\\d+)&sig=([0-9a-f]+)");

    @TempDir
    Path root;

    private LocalStorageService service;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties("local", root.toString(), "test-secret-0123456789", 900);
        service = new LocalStorageService(props);
    }

    @Test
    void putThenExistsAndSignedUrlVerifies() {
        String key = service.put("images/met/1/original.jpg", "hello".getBytes(StandardCharsets.UTF_8), "image/jpeg");
        assertThat(key).isEqualTo("images/met/1/original.jpg");
        assertThat(service.exists(key)).isTrue();
        assertThat(service.provider()).isEqualTo("local");

        String url = service.signedUrl(key);
        Matcher m = SIG.matcher(url);
        assertThat(m.find()).isTrue();
        long exp = Long.parseLong(m.group(1));
        assertThat(service.verify(key, exp, m.group(2))).isTrue();
        // 改 key 后签名不再成立
        assertThat(service.verify("images/met/2/original.jpg", exp, m.group(2))).isFalse();
    }

    @Test
    void expiredSignatureIsRejected() {
        String key = service.put("a/b.webp", new byte[]{1, 2}, "image/webp");
        String url = service.signedUrl(key, -10);
        Matcher m = SIG.matcher(url);
        assertThat(m.find()).isTrue();
        assertThat(service.verify(key, Long.parseLong(m.group(1)), m.group(2))).isFalse();
    }

    @Test
    void pathTraversalIsBlocked() {
        assertThatThrownBy(() -> service.put("../evil.txt", new byte[]{1}, "text/plain"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("越出存储根目录");
    }

    @Test
    void deleteIsIdempotent() {
        String key = service.put("x/y.jpg", new byte[]{1}, "image/jpeg");
        service.delete(key);
        service.delete(key);
        assertThat(service.exists(key)).isFalse();
    }
}
