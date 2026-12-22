package com.cycads.app.wallora.api.ingest;

import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.account.security.RequirePermission;
import com.cycads.app.wallora.common.api.ApiResponse;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.pipeline.service.PushIngestService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 管理端 · Push 推送通道（ADR-009）：Chrome 扩展等客户端把页面里勾选的图片推入系统。
 *
 * <p>两种请求形态：
 * <ul>
 *   <li>{@code application/json}：{@code { items: [{ originalUrl, pageUrl, pageTitle, ... }] }}，URL 模式；</li>
 *   <li>{@code multipart/form-data}：part {@code manifest}（同上的 JSON）+ 可选文件 part
 *       {@code file0}、{@code file1}…（与 items 下标对应）；带文件的条目走 bytes 模式，
 *       其余走 URL 模式。</li>
 * </ul>
 *
 * <p>入队后立即触发一次 {@code chrome-push} 采集批次并返回汇总；重复条目按幂等键跳过。
 * 需要 {@code ingest:run} 权限（管理员默认拥有）。
 */
@RestController
@RequestMapping("/api/admin/push")
@RequiredArgsConstructor
public class AdminPushController {

    private final PushIngestService pushService;

    public record PushManifest(List<PushItem> items) {
    }

    public record PushItem(
            String originalUrl, String pageUrl, String pageTitle, String alt,
            Integer naturalWidth, Integer naturalHeight, String referrer,
            String capturedAt, String extensionVersion) {
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequirePermission("ingest:run")
    public ApiResponse<PushIngestService.PushResult> pushJson(@RequestBody PushManifest manifest) {
        List<PushItem> items = manifest == null || manifest.items() == null ? List.of() : manifest.items();
        List<PushIngestService.PushItemCommand> commands = items.stream()
                .map(item -> toCommand(item, null, null))
                .toList();
        return ApiResponse.ok(pushService.push(commands));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("ingest:run")
    public ApiResponse<PushIngestService.PushResult> pushMultipart(
            @RequestPart("manifest") PushManifest manifest,
            MultipartHttpServletRequest request) {
        List<PushItem> items = manifest == null || manifest.items() == null ? List.of() : manifest.items();
        List<PushIngestService.PushItemCommand> commands = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            MultipartFile file = request.getFile("file" + i);
            byte[] bytes = null;
            String contentType = null;
            if (file != null && !file.isEmpty()) {
                try {
                    bytes = file.getBytes();
                } catch (IOException e) {
                    throw PipelineException.badRequest("读取上传文件失败: file{}", i);
                }
                contentType = file.getContentType();
            }
            commands.add(toCommand(items.get(i), bytes, contentType));
        }
        return ApiResponse.ok(pushService.push(commands));
    }

    private static PushIngestService.PushItemCommand toCommand(PushItem item, byte[] bytes, String contentType) {
        if (item == null) {
            return null;
        }
        return new PushIngestService.PushItemCommand(
                item.originalUrl(), item.pageUrl(), item.pageTitle(), item.alt(),
                item.naturalWidth(), item.naturalHeight(), item.referrer(),
                item.capturedAt(), item.extensionVersion(), contentType, bytes);
    }
}
