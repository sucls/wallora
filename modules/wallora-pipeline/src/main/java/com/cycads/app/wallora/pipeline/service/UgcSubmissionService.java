package com.cycads.app.wallora.pipeline.service;

import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import com.cycads.app.wallora.ingest.support.ImageMetadataExtractor;
import com.cycads.app.wallora.pipeline.domain.ImageSubmission;
import com.cycads.app.wallora.pipeline.error.PipelineException;
import com.cycads.app.wallora.pipeline.query.ImageSubmissionRepository;
import com.cycads.app.wallora.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 用户上传共享（UGC 投稿）：登录用户选图投稿 → 先审后发 → 审核通过才创建公开图片并生成派生图。
 *
 * <p>合法内容底座要求用户确认拥有著作权或合法授权；不公开 EXIF/GPS（提取开关关闭），
 * SHA-256 去重避免重复投稿；每日配额按用户自然日限制。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UgcSubmissionService {

    private static final String SOURCE = "ugc";
    private static final String LICENSE = "UGC 用户授权";

    public record UploadCommand(Long userId, String title, Long categoryId, String notes, byte[] bytes) {
    }

    public record SubmissionView(
            Long id, Long userId, String title, Long categoryId, String notes,
            long fileSize, String contentType, String sha256, int width, int height,
            String status, Long imageId, String reviewReason, String previewUrl,
            OffsetDateTime createdAt, OffsetDateTime reviewedAt
    ) {
    }

    private final ImageSubmissionRepository submissionRepository;
    private final ImageRepository imageRepository;
    private final StorageService storageService;
    private final ImageDerivativeScheduler derivativeScheduler;
    private final UgcProperties properties;

    @Transactional
    public SubmissionView submit(UploadCommand command) {
        if (command.userId() == null) {
            throw PipelineException.badRequest("投稿需要登录账号");
        }
        byte[] bytes = command.bytes();
        if (bytes == null || bytes.length == 0 || bytes.length > properties.maxBytes()) {
            throw PipelineException.badRequest("图片不可为空且不超过 {} MB", properties.maxBytes() / 1024 / 1024);
        }
        String title = command.title() == null ? "" : command.title().trim();
        if (title.isEmpty() || title.length() > 200) {
            throw PipelineException.badRequest("标题必填且不超过 200 字符");
        }
        ImageMetadataExtractor.AssetInfo meta = ImageMetadataExtractor.extract(bytes, null, false);
        if (!List.of("image/jpeg", "image/png", "image/webp", "image/gif").contains(meta.contentType())) {
            throw PipelineException.badRequest("仅支持 JPEG / PNG / WebP / GIF 格式");
        }
        ImageDimensions.Size size = ImageDimensions.of(bytes);
        if (Math.max(size.width(), size.height()) < properties.minLongSide()) {
            throw PipelineException.badRequest("图片最长边需不小于 {} px", properties.minLongSide());
        }
        if (imageRepository.existsBySha256(meta.sha256())
                || submissionRepository.countActiveByHash(command.userId(), meta.sha256()) > 0) {
            throw PipelineException.conflict("该图片已投稿或已入库，请勿重复上传");
        }
        OffsetDateTime startOfDay = OffsetDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0);
        if (submissionRepository.countByUserSince(command.userId(), startOfDay) >= properties.dailyQuota()) {
            throw PipelineException.quotaExceeded("今日投稿额度已用完（上限 {} 张）", properties.dailyQuota());
        }

        String ext = extension(meta.contentType());
        String key = "ugc/" + command.userId() + "/" + meta.sha256() + "." + ext;
        storageService.put(key, bytes, meta.contentType());
        ImageSubmission submission = ImageSubmission.create(command.userId(), title, command.categoryId(),
                command.notes(), key, meta.contentType(), bytes.length, meta.sha256(),
                size.width(), size.height());
        submission = submissionRepository.save(submission);
        log.info("收到 UGC 投稿: submissionId={} userId={} sha256={}", submission.getId(), command.userId(), meta.sha256());
        return toView(submission);
    }

    @Transactional(readOnly = true)
    public List<SubmissionView> listByUser(Long userId) {
        return submissionRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(this::toView).toList();
    }

    @Transactional(readOnly = true)
    public List<SubmissionView> listForReview(String status) {
        List<ImageSubmission> rows = status == null || status.isBlank()
                ? submissionRepository.findByOrderByCreatedAtDesc()
                : submissionRepository.findByStatusOrderByCreatedAtDesc(status.trim().toUpperCase());
        return rows.stream().map(this::toView).toList();
    }

    @Transactional
    public SubmissionView approve(Long id, Long reviewerId, Long categoryOverride, String titleOverride) {
        ImageSubmission submission = require(id);
        if (!submission.isPending()) {
            throw PipelineException.conflict("投稿 {} 当前状态为 {}，无法审核通过", id, submission.getStatus());
        }
        ImageDraft draft = ImageDraft.builder()
                .title(titleOverride == null || titleOverride.isBlank() ? submission.getTitle() : titleOverride.trim())
                .author("Wallora 用户 " + submission.getUserId())
                .categoryId(categoryOverride != null ? categoryOverride : submission.getCategoryId())
                .mediaType("image")
                .width(submission.getWidth())
                .height(submission.getHeight())
                .license(LICENSE)
                .rightsFlags(Map.of(
                        "canDisplay", true,
                        "canRedistribute", true,
                        "attributionRequired", false,
                        "ugcAuthorized", true))
                .source(SOURCE)
                .externalId(String.valueOf(submission.getId()))
                .fetchedAt(OffsetDateTime.now())
                .provenance(Map.of("submissionId", submission.getId(), "submitterId", submission.getUserId()))
                .originalKey(submission.getOriginalKey())
                .visibility(com.cycads.app.wallora.content.domain.ImageVisibility.PUBLIC)
                .contentType(submission.getContentType())
                .fileSize(submission.getFileSize())
                .sha256(submission.getSha256())
                .build();
        Image image = imageRepository.save(Image.create(draft));
        image.publish(reviewerId);
        submission.approve(image.getId(), reviewerId);
        log.info("UGC 投稿审核通过: submissionId={} imageId={} reviewerId={}", id, image.getId(), reviewerId);
        // 事务提交后由接入层调用 scheduleDerivatives 生成派生图，避免失败回滚发布
        return toView(submission);
    }

    /** 审核通过后调用：由接入层在事务提交后触发派生图后台生成（避免失败回滚发布）。 */
    public void scheduleDerivatives(Long submissionId) {
        ImageSubmission submission = require(submissionId);
        if (submission.getImageId() == null) {
            return;
        }
        imageRepository.findById(submission.getImageId()).ifPresent(derivativeScheduler::schedule);
    }

    @Transactional
    public SubmissionView reject(Long id, String reason, Long reviewerId) {
        ImageSubmission submission = require(id);
        if (!submission.isPending()) {
            throw PipelineException.conflict("投稿 {} 当前状态为 {}，无法驳回", id, submission.getStatus());
        }
        submission.reject(reason == null ? "" : reason.trim(), reviewerId);
        storageService.delete(submission.getOriginalKey());
        return toView(submission);
    }

    @Transactional
    public SubmissionView revoke(Long id, Long userId) {
        ImageSubmission submission = submissionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> PipelineException.notFound("投稿 {} 不存在", id));
        if (!submission.isPending()) {
            throw PipelineException.conflict("仅待审核投稿可自行撤回");
        }
        submission.revoke("用户撤回");
        storageService.delete(submission.getOriginalKey());
        return toView(submission);
    }

    @Transactional
    public SubmissionView takedown(Long id, String reason, Long reviewerId) {
        ImageSubmission submission = require(id);
        if (!ImageSubmission.STATUS_APPROVED.equals(submission.getStatus())) {
            throw PipelineException.conflict("仅已通过投稿可下架");
        }
        if (submission.getImageId() != null) {
            imageRepository.findById(submission.getImageId()).ifPresent(image -> image.disable(reason));
        }
        submission.revoke(reason == null ? "管理端下架" : reason.trim());
        return toView(submission);
    }

    @Transactional(readOnly = true)
    public ImageSubmission require(Long id) {
        return submissionRepository.findById(id)
                .orElseThrow(() -> PipelineException.notFound("投稿 {} 不存在", id));
    }

    private SubmissionView toView(ImageSubmission s) {
        String previewUrl = "local".equals(storageService.provider())
                ? storageService.signedUrl(s.getOriginalKey(), 3600)
                : null;
        return new SubmissionView(s.getId(), s.getUserId(), s.getTitle(), s.getCategoryId(), s.getNotes(),
                s.getFileSize(), s.getContentType(), s.getSha256(), s.getWidth(), s.getHeight(),
                s.getStatus(), s.getImageId(), s.getReviewReason(), previewUrl, s.getCreatedAt(), s.getReviewedAt());
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> "jpg";
        };
    }
}
