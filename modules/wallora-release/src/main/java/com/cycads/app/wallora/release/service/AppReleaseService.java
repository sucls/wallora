package com.cycads.app.wallora.release.service;

import com.cycads.app.wallora.release.domain.AppRelease;
import com.cycads.app.wallora.release.error.ReleaseException;
import com.cycads.app.wallora.release.query.AppReleaseRepository;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 应用版本发布：APK 存档、唯一当前发布版本、强制更新标记与历史回滚。
 *
 * <p>发布清单与历史包对所有客户端公开（无需登录），写入与状态变更由管理端权限点 {@code releases:manage} 守卫。
 * 文件字节统一经 {@link StorageService} 读写，不直接依赖本机 nginx 静态目录。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AppReleaseService {

    private static final String APK_CONTENT_TYPE = "application/vnd.android.package-archive";

    private final AppReleaseRepository repository;
    private final StorageService storageService;
    private final AppReleaseProperties properties;

    public record UploadCommand(
            String platform,
            String channel,
            String versionName,
            long versionCode,
            String notes,
            boolean forceUpdate,
            long minVersionCode,
            boolean publish,
            byte[] apkBytes
    ) {
    }

    public record Manifest(
            String platform,
            String versionName,
            long versionCode,
            String apkUrl,
            String downloadUrl,
            long size,
            String sha256,
            String notes,
            String publishedAt,
            boolean forceUpdate,
            long minVersionCode
    ) {
    }

    public record ReleaseView(
            Long id,
            String platform,
            String channel,
            String versionName,
            long versionCode,
            long size,
            String sha256,
            String notes,
            boolean forceUpdate,
            long minVersionCode,
            String status,
            OffsetDateTime publishedAt,
            OffsetDateTime createdAt,
            String apkUrl,
            String downloadUrl
    ) {
    }

    /** 公开兼容清单（admin 与客户端共用）：取当前 platform+channel 下唯一 PUBLISHED 版本。 */
    public Optional<Manifest> currentManifest(String platform, String channel) {
        return repository.findFirstByPlatformAndChannelAndStatusOrderByVersionCodeDesc(
                        normalizePlatform(platform), normalizeChannel(channel), AppRelease.STATUS_PUBLISHED)
                .map(this::toManifest);
    }

    public Optional<AppRelease> currentPublished(String platform, String channel) {
        return repository.findFirstByPlatformAndChannelAndStatusOrderByVersionCodeDesc(
                normalizePlatform(platform), normalizeChannel(channel), AppRelease.STATUS_PUBLISHED);
    }

    @Transactional(readOnly = true)
    public List<ReleaseView> list() {
        return repository.findAllByOrderByVersionCodeDesc().stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public AppRelease require(Long id) {
        return repository.findById(id).orElseThrow(() -> ReleaseException.notFound("发布版本 {} 不存在", id));
    }

    /** 上传并归档 APK；versionCode 必须严格大于同渠道历史最大值，避免客户端降级。 */
    @Transactional
    public ReleaseView upload(UploadCommand command) {
        if (command == null || command.apkBytes() == null || command.apkBytes().length == 0) {
            throw ReleaseException.badRequest("APK 文件不可为空");
        }
        byte[] bytes = command.apkBytes();
        if (bytes.length > properties.maxBytes()) {
            throw ReleaseException.badRequest("APK 超过大小上限 {} MB", properties.maxBytes() / 1024 / 1024);
        }
        if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K' || bytes[2] != 3 || bytes[3] != 4) {
            throw ReleaseException.badRequest("文件不是有效的 APK（ZIP）包");
        }
        String platform = normalizePlatform(command.platform());
        String channel = normalizeChannel(command.channel());
        String versionName = command.versionName() == null ? "" : command.versionName().trim();
        if (!versionName.matches("[0-9]+(\\.[0-9]+){0,3}")) {
            throw ReleaseException.badRequest("versionName 格式应为 x.y.z，实际：{}", versionName);
        }
        if (command.versionCode() <= 0 || command.versionCode() > Integer.MAX_VALUE) {
            throw ReleaseException.badRequest("versionCode 必须为正整数且不超过 2147483647");
        }
        if (repository.findByPlatformAndChannelAndVersionCode(platform, channel, command.versionCode()).isPresent()) {
            throw ReleaseException.conflict("versionCode {} 已存在", command.versionCode());
        }
        long maxCode = repository.findMaxVersionCode(platform, channel).orElse(0L);
        if (command.versionCode() <= maxCode) {
            throw ReleaseException.conflict("versionCode {} 必须大于当前最大版本 {}", command.versionCode(), maxCode);
        }
        if (command.minVersionCode() < 0 || command.minVersionCode() > command.versionCode()) {
            throw ReleaseException.badRequest("minVersionCode 应在 0 与 versionCode 之间");
        }

        String sha256 = sha256(bytes);
        String apkKey = "releases/" + platform + "/" + channel + "/" + command.versionCode() + "/wallora-android.apk";
        storageService.put(apkKey, bytes, APK_CONTENT_TYPE);
        AppRelease release = AppRelease.create(
                platform, channel, versionName, command.versionCode(), apkKey, bytes.length, sha256,
                command.notes(), command.forceUpdate(), command.minVersionCode(), command.publish());
        // IDENTITY 主键的 save 会立即 INSERT；必须先归档同渠道旧发布版本，否则部分唯一索引冲突。
        if (release.isPublished()) {
            repository.archiveOthers(platform, channel, -1L);
        }
        release = repository.save(release);
        pruneHistory(platform, channel);
        log.info("已上传应用发布版本: {} {} ({}) published={}", platform, versionName, command.versionCode(), release.isPublished());
        return toView(release);
    }

    /** 发布指定历史版本（同时用于回滚：归档当前 PUBLISHED，激活目标版本）。 */
    @Transactional
    public ReleaseView publish(Long id) {
        AppRelease target = require(id);
        repository.archiveOthers(target.getPlatform(), target.getChannel(), target.getId());
        target.markPublished();
        repository.save(target);
        log.info("已发布应用版本: {} {} ({})", target.getPlatform(), target.getVersionName(), target.getVersionCode());
        return toView(target);
    }

    /** 下线当前发布版本：此后兼容清单返回 404，客户端不会收到更新提示。 */
    @Transactional
    public void unpublish(Long id) {
        AppRelease target = require(id);
        if (!target.isPublished()) {
            throw ReleaseException.conflict("版本 {} 不是当前发布版本", id);
        }
        target.markArchived();
        repository.save(target);
        log.info("已下线应用版本: {} {} ({})", target.getPlatform(), target.getVersionName(), target.getVersionCode());
    }

    /** 按平台与渠道取指定版本的 APK 存档信息（供下载接口使用）。 */
    @Transactional(readOnly = true)
    public AppRelease apkForDownload(Long id) {
        return require(id);
    }

    private void pruneHistory(String platform, String channel) {
        List<AppRelease> all = repository.findByPlatformAndChannelOrderByVersionCodeDesc(platform, channel);
        if (all.size() <= properties.maxHistory()) {
            return;
        }
        for (AppRelease old : all.stream()
                .sorted(Comparator.comparingLong(AppRelease::getVersionCode).reversed())
                .skip(properties.maxHistory())
                .toList()) {
            if (old.isPublished()) {
                continue;
            }
            repository.delete(old);
            storageService.delete(old.getApkKey());
        }
    }

    private Manifest toManifest(AppRelease release) {
        return new Manifest(
                release.getPlatform(),
                release.getVersionName(),
                release.getVersionCode(),
                release.legacyApkUrl(),
                "/api/v1/app/releases/" + release.getId() + "/download",
                release.getSize(),
                release.getSha256(),
                release.getNotes(),
                release.getPublishedAt() == null ? null : release.getPublishedAt().toString(),
                release.isForceUpdate(),
                release.getMinVersionCode()
        );
    }

    private ReleaseView toView(AppRelease release) {
        Manifest manifest = toManifest(release);
        return new ReleaseView(
                release.getId(), release.getPlatform(), release.getChannel(), release.getVersionName(),
                release.getVersionCode(), release.getSize(), release.getSha256(), release.getNotes(),
                release.isForceUpdate(), release.getMinVersionCode(), release.getStatus(),
                release.getPublishedAt(), release.getCreatedAt(), manifest.apkUrl(), manifest.downloadUrl());
    }

    private static String normalizePlatform(String platform) {
        return platform == null || platform.isBlank() ? AppRelease.PLATFORM_ANDROID : platform.trim().toLowerCase();
    }

    private static String normalizeChannel(String channel) {
        return channel == null || channel.isBlank() ? AppRelease.CHANNEL_DEFAULT : channel.trim();
    }

    private static String sha256(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
