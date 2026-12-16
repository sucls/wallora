package com.cycads.app.wallora.api.content;

import com.cycads.app.wallora.storage.StorageService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 本地存储文件下发：{@code GET /files/{key}?exp=&sig=[&download=1]}。
 *
 * <p>只认 {@link StorageService#verifySignature(String, long, String)} 通过的有时效地址；
 * 签名不匹配或过期返回 403，不泄露文件是否存在。文件内容不经过鉴权中间件，匿名可访问。
 * 切换 OSS 后由 CDN 直连签名地址，此控制器不参与。
 */
@RestController
@RequiredArgsConstructor
public class FileController {

    private static final String FORBIDDEN_BODY =
            "{\"code\":40300,\"message\":\"文件链接无效或已过期\",\"data\":null}";

    private final StorageService storageService;

    @GetMapping("/files/**")
    public ResponseEntity<byte[]> serve(HttpServletRequest request,
                                        @RequestParam(required = false) Long exp,
                                        @RequestParam(required = false) String sig,
                                        @RequestParam(name = "download", required = false, defaultValue = "false")
                                        boolean download) {
        String key = resolveKey(request);
        if (key == null || key.isBlank() || key.contains("..")) {
            return ResponseEntity.notFound().build();
        }
        if (exp == null || sig == null || !storageService.verifySignature(key, exp, sig)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(FORBIDDEN_BODY.getBytes(StandardCharsets.UTF_8));
        }
        if (!storageService.exists(key)) {
            return ResponseEntity.notFound().build();
        }
        byte[] bytes = storageService.read(key);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(contentType(key)));
        headers.setContentLength(bytes.length);
        headers.setCacheControl("private, max-age=1800");
        headers.set("X-Content-Type-Options", "nosniff");
        if (download) {
            String filename = key.substring(key.lastIndexOf('/') + 1);
            headers.setContentDisposition(ContentDisposition.attachment()
                    .filename("wallora-" + filename)
                    .build());
        }
        return new ResponseEntity<>(bytes, headers, HttpStatus.OK);
    }

    private static String resolveKey(HttpServletRequest request) {
        String uri = request.getRequestURI();
        int index = uri.indexOf("/files/");
        if (index < 0) {
            return null;
        }
        String raw = uri.substring(index + "/files/".length());
        return UriUtils.decode(raw, StandardCharsets.UTF_8);
    }

    private static String contentType(String key) {
        String lower = key.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".avif")) {
            return "image/avif";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        return MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }
}
