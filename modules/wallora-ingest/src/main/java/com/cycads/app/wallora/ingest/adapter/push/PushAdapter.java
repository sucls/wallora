package com.cycads.app.wallora.ingest.adapter.push;

import com.cycads.app.wallora.ingest.adapter.api.http.HttpTransport;
import com.cycads.app.wallora.ingest.adapter.api.http.JdkHttpTransport;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.spi.PushInboxPort;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Push 推送通道适配器（ADR-009）：消费 {@code ingest_push_inbox} 收件箱里由 Chrome 扩展等客户端
 * 推送的图片条目，复用统一入库管道。
 *
 * <p>两种取回模式由条目自动决定：
 * <ul>
 *   <li>bytes 模式：客户端（页面上下文）已取回图片字节并暂存到对象存储，acquire 读取暂存字节；</li>
 *   <li>URL 模式：acquire 直接下载 {@code originalUrl}，带 {@code Referer: pageUrl} 适配防盗链。</li>
 * </ul>
 *
 * <p>幂等键由服务端在入队时计算（bytes 模式 = 内容 SHA-256；URL 模式 = pageUrl+originalUrl 的 SHA-256）。
 * 权利位一律 {@link RightsFlags#unknown()}：入库即 PRIVATE，不对外公开。acquire 成功取回字节后即标记
 * 收件箱条目已处理（后续校验/解析失败不回重试）；取图失败保留待处理并在下次批次重试。
 */
@Component
public class PushAdapter implements IngestAdapter {

    /** 固定图源名，与 push 接口入队后触发的采集源一致。 */
    public static final String SOURCE_KEY = "chrome-push";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };
    private static final String HINTS_STAGED_KEY = "stagedKey";

    private final PushInboxPort inbox;
    private final HttpTransport http;

    @Autowired
    public PushAdapter(PushInboxPort inbox) {
        this(inbox, new JdkHttpTransport());
    }

    /** 测试/定制用：注入传输实现。 */
    public PushAdapter(PushInboxPort inbox, HttpTransport http) {
        this.inbox = inbox;
        this.http = http;
    }

    @Override
    public String sourceKey() {
        return SOURCE_KEY;
    }

    @Override
    public AdapterType adapterType() {
        return AdapterType.PUSH;
    }

    @Override
    public List<Candidate> discover(DiscoverRequest request) {
        int limit = request.maxResults() <= 0 ? 20 : Math.min(request.maxResults(), 100);
        List<Candidate> out = new ArrayList<>();
        for (PushInboxPort.PushItem item : inbox.findPending(limit)) {
            Map<String, String> hints = new LinkedHashMap<>();
            hints.put("pendingId", String.valueOf(item.id()));
            putIfPresent(hints, "originalUrl", item.originalUrl());
            putIfPresent(hints, "contentType", item.contentType());
            putIfPresent(hints, HINTS_STAGED_KEY, item.stagedKey());
            putIfPresent(hints, "payload", writeJson(item.payload()));
            out.add(new Candidate(item.externalId(), String.valueOf(item.id()), hints));
        }
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        Long id = parseId(candidate);
        String stagedKey = candidate.hints().get(HINTS_STAGED_KEY);
        try {
            FetchedAsset asset = stagedKey != null && !stagedKey.isBlank()
                    ? fromStaged(candidate, stagedKey)
                    : fromUrl(candidate);
            inbox.markProcessed(id, stagedKey);
            return asset;
        } catch (RuntimeException e) {
            if (stagedKey != null && !stagedKey.isBlank() && e instanceof IllegalStateException
                    && e.getMessage() != null && e.getMessage().startsWith("推送暂存字节不存在")) {
                // 暂存字节丢失不可恢复：同样标记已处理，避免该条永久占据待处理队列
                inbox.markProcessed(id, stagedKey);
            }
            inbox.markFailed(id, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            throw e;
        }
    }

    private FetchedAsset fromStaged(Candidate candidate, String stagedKey) {
        byte[] bytes = inbox.loadStagedBytes(stagedKey);
        if (bytes == null || bytes.length == 0) {
            throw new IllegalStateException("推送暂存字节不存在: " + stagedKey);
        }
        String contentType = candidate.hints().getOrDefault("contentType", "application/octet-stream");
        return new FetchedAsset(bytes, contentType, rawMeta(candidate));
    }

    private FetchedAsset fromUrl(Candidate candidate) {
        String url = candidate.hints().get("originalUrl");
        if (url == null || url.isBlank()) {
            throw new IllegalStateException("推送条目缺少图片地址: " + candidate.externalId());
        }
        Map<String, String> headers = new LinkedHashMap<>();
        String referer = text(readPayload(candidate.hints().get("payload")).get("pageUrl"));
        if (referer != null) {
            headers.put("Referer", referer);
        }
        HttpTransport.Response response = http.send(new HttpTransport.Request("GET", url, headers, null));
        byte[] bytes = response.body();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalStateException("图片响应为空: " + url);
        }
        String contentType = response.contentType() == null || response.contentType().isBlank()
                ? "image/jpeg" : response.contentType();
        return new FetchedAsset(bytes, contentType, rawMeta(candidate));
    }

    @Override
    public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
        ImageDimensions.Size size = ImageDimensions.of(asset.bytes());
        Map<String, Object> payload = readPayload(candidate.hints().get("payload"));
        String originalUrl = candidate.hints().getOrDefault("originalUrl", text(payload.get("originalUrl")));
        String pageTitle = text(payload.get("pageTitle"));
        return NormalizedItem.builder()
                .source(SOURCE_KEY)
                .externalId(candidate.externalId())
                .title(firstNonBlank(pageTitle, fileName(originalUrl), candidate.externalId()))
                .author(text(payload.get("author")))
                .sourcePage(text(payload.get("pageUrl")))
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license("用户手动推送，仅个人留存（未确权）")
                .rightsFlags(RightsFlags.unknown())
                .originalUrl(originalUrl)
                .extra(payload)
                .provenance("{\"via\":\"push\",\"channel\":\"chrome-extension\"}")
                .build();
    }

    private static Long parseId(Candidate candidate) {
        try {
            return Long.valueOf(candidate.ref());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("推送候选缺少收件箱 ID: " + candidate.ref());
        }
    }

    private static String rawMeta(Candidate candidate) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("source", SOURCE_KEY);
        meta.put("externalId", candidate.externalId());
        candidate.hints().forEach((k, v) -> {
            if (!HINTS_STAGED_KEY.equals(k)) {
                meta.put(k, v);
            }
        });
        return writeJson(meta);
    }

    private static String writeJson(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("推送元信息序列化失败", e);
        }
    }

    private static Map<String, Object> readPayload(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(json, MAP_TYPE);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String s = String.valueOf(value).trim();
        return s.isEmpty() ? null : s;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    private static String fileName(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String path = url;
        int q = path.indexOf('?');
        if (q >= 0) {
            path = path.substring(0, q);
        }
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.isBlank() ? null : name;
    }

    private static void putIfPresent(Map<String, String> hints, String key, String value) {
        if (value != null && !value.isBlank()) {
            hints.put(key, value);
        }
    }
}
