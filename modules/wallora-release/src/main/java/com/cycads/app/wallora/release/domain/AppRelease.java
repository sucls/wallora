package com.cycads.app.wallora.release.domain;

import com.cycads.app.wallora.release.error.ReleaseException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * 客户端应用发布记录：一次上传对应一个不可变的 APK 存档，发布/下线/回滚只改状态。
 *
 * <p>同一 platform + channel 下最多一条 {@code PUBLISHED} 记录，由数据库部分唯一索引保证；
 * 历史版本保留以便回滚与旧包下载。
 */
@Entity
@Table(name = "sys_app_releases")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AppRelease {

    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_ARCHIVED = "ARCHIVED";
    public static final String PLATFORM_ANDROID = "android";
    public static final String CHANNEL_DEFAULT = "default";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "platform", nullable = false, length = 16)
    private String platform;

    @Column(name = "channel", nullable = false, length = 32)
    private String channel;

    @Column(name = "version_name", nullable = false, length = 32)
    private String versionName;

    @Column(name = "version_code", nullable = false)
    private long versionCode;

    /** APK 在 StorageService 中的对象键（数据库只存 key，不存 URL）。 */
    @Column(name = "apk_key", nullable = false, length = 255)
    private String apkKey;

    @Column(name = "size", nullable = false)
    private long size;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "notes", nullable = false, length = 2000)
    private String notes;

    /** 强制更新开关：新版本后台标记后，新版客户端可据此阻止跳过。 */
    @Column(name = "force_update", nullable = false)
    private boolean forceUpdate;

    /** 最低兼容 versionCode：低于此版本必须更新（0 表示未启用）。 */
    @Column(name = "min_version_code", nullable = false)
    private long minVersionCode;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    public static AppRelease create(String platform, String channel, String versionName, long versionCode,
                                    String apkKey, long size, String sha256, String notes,
                                    boolean forceUpdate, long minVersionCode, boolean publish) {
        if (versionName == null || versionName.isBlank() || versionName.length() > 32) {
            throw ReleaseException.badRequest("versionName 必填且不超过 32 字符");
        }
        if (versionCode <= 0) {
            throw ReleaseException.badRequest("versionCode 必须为正整数");
        }
        if (apkKey == null || apkKey.isBlank()) {
            throw ReleaseException.badRequest("apkKey 不可为空");
        }
        if (sha256 == null || !sha256.matches("[0-9a-fA-F]{64}")) {
            throw ReleaseException.badRequest("sha256 必须为 64 位十六进制串");
        }
        if (minVersionCode < 0) {
            throw ReleaseException.badRequest("minVersionCode 不可为负");
        }
        AppRelease release = new AppRelease();
        release.platform = platform == null || platform.isBlank() ? PLATFORM_ANDROID : platform.trim().toLowerCase();
        release.channel = channel == null || channel.isBlank() ? CHANNEL_DEFAULT : channel.trim();
        release.versionName = versionName.trim();
        release.versionCode = versionCode;
        release.apkKey = apkKey;
        release.size = size;
        release.sha256 = sha256.toLowerCase();
        release.notes = notes == null ? "" : notes.trim();
        release.forceUpdate = forceUpdate;
        release.minVersionCode = minVersionCode;
        release.status = publish ? STATUS_PUBLISHED : STATUS_ARCHIVED;
        OffsetDateTime now = OffsetDateTime.now();
        release.createdAt = now;
        release.publishedAt = publish ? now : null;
        return release;
    }

    public void markPublished() {
        this.status = STATUS_PUBLISHED;
        this.publishedAt = OffsetDateTime.now();
    }

    public void markArchived() {
        this.status = STATUS_ARCHIVED;
        this.publishedAt = null;
    }

    public boolean isPublished() {
        return STATUS_PUBLISHED.equals(this.status);
    }

    /** 兼容清单中的 apkUrl：根路径由 nginx 反代到后端当前发布版本，旧版 App 无需改动。 */
    public String legacyApkUrl() {
        return "/wallora-update/wallora-android.apk";
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof AppRelease that)) return false;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
