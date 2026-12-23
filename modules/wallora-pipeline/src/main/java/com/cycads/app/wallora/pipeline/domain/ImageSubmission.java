package com.cycads.app.wallora.pipeline.domain;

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

/** 用户投稿记录：先审后发，审核通过后才生成 cms_images 记录。 */
@Entity
@Table(name = "cms_image_submissions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImageSubmission {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_REVOKED = "REVOKED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "notes", nullable = false, length = 2000)
    private String notes;

    @Column(name = "original_key", nullable = false, length = 255)
    private String originalKey;

    @Column(name = "content_type", nullable = false, length = 64)
    private String contentType;

    @Column(name = "file_size", nullable = false)
    private long fileSize;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "image_id")
    private Long imageId;

    @Column(name = "review_reason", length = 255)
    private String reviewReason;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private OffsetDateTime reviewedAt;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static ImageSubmission create(Long userId, String title, Long categoryId, String notes,
                                         String originalKey, String contentType, long fileSize,
                                         String sha256, int width, int height) {
        ImageSubmission s = new ImageSubmission();
        s.userId = userId;
        s.title = title;
        s.categoryId = categoryId;
        s.notes = notes == null ? "" : notes;
        s.originalKey = originalKey;
        s.contentType = contentType;
        s.fileSize = fileSize;
        s.sha256 = sha256;
        s.width = width;
        s.height = height;
        s.status = STATUS_PENDING;
        OffsetDateTime now = OffsetDateTime.now();
        s.createdAt = now;
        s.updatedAt = now;
        return s;
    }

    public void approve(Long imageId, Long reviewerId) {
        this.status = STATUS_APPROVED;
        this.imageId = imageId;
        this.reviewedBy = reviewerId;
        this.reviewedAt = OffsetDateTime.now();
        this.updatedAt = this.reviewedAt;
    }

    public void reject(String reason, Long reviewerId) {
        this.status = STATUS_REJECTED;
        this.reviewReason = reason;
        this.reviewedBy = reviewerId;
        this.reviewedAt = OffsetDateTime.now();
        this.updatedAt = this.reviewedAt;
    }

    public void revoke(String reason) {
        this.status = STATUS_REVOKED;
        this.reviewReason = reason;
        this.updatedAt = OffsetDateTime.now();
    }

    public boolean isPending() {
        return STATUS_PENDING.equals(status);
    }
}
