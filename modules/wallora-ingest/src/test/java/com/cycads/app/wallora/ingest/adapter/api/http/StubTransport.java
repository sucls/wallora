package com.cycads.app.wallora.ingest.adapter.api.http;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** API 适配器测试桩：可路由的假传输 + 合成 PNG。不访问网络、不消耗来源配额。 */
public final class StubTransport implements HttpTransport {

    public final Map<String, Response> routes = new HashMap<>();
    public final List<String> requested = new ArrayList<>();

    public StubTransport route(String url, Response response) {
        routes.put(url, response);
        return this;
    }

    @Override
    public Response get(String url) {
        requested.add(url);
        Response r = routes.get(url);
        if (r != null) {
            return r;
        }
        throw new ApiHttpException("HTTP 404: " + url, 404);
    }

    public static Response json(String body) {
        return new Response(200, body.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    public static Response image(byte[] bytes, String contentType) {
        return new Response(200, bytes, contentType);
    }

    /** 生成指定尺寸的 PNG 字节，供尺寸解析断言使用。 */
    public static byte[] png(int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
