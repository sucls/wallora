package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.CategoryRepository;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 管理端图库服务：全状态图片检索、详情、单图编辑、批量操作（按 ID 或按图源/筛选条件）、
 * 以及基于规则（标题关键词 + 主色 + 分类）的标签建议。
 *
 * <p>状态与可见性迁移一律经 {@link Image} 领域方法，服务只做参数校验与编排；
 * 「公开 / 上架」不再因权利位或原状态阻断，违规风险通过批量结果 {@code warnings} 或前端提示告知操作者。
 * 标签推荐目前是确定性规则（可解释），后续可替换为 CLIP / 大模型，接口不变。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AdminImageService {

    private static final int DEFAULT_PAGE_SIZE = 48;
    private static final int MAX_PAGE_SIZE = 200;
    private static final int MAX_SUGGESTIONS = 8;
    private static final int MAX_FAILURES = 20;

    private static final Set<String> STATUSES = Set.of(
            "pending_review", "published", "rejected", "disabled", "private");
    private static final String STATUS_PENDING = "pending_review";
    private static final String STATUS_PUBLISHED = "published";
    private static final String STATUS_REJECTED = "rejected";
    private static final String STATUS_DISABLED = "disabled";
    private static final String VISIBILITY_PRIVATE = "private";

    /** 标签词表：标题关键词 → {type, name}。 */
    private static final Map<String, String[]> TITLE_KEYWORDS = titleKeywords();
    /** 主色近似词表：{r,g,b, 中文色名}。 */
    private static final Object[][] COLOR_PALETTE = {
            {0, 0, 0, "黑"}, {255, 255, 255, "白"}, {128, 128, 128, "灰"},
            {220, 38, 38, "红"}, {249, 115, 22, "橙"}, {250, 204, 21, "黄"},
            {34, 197, 94, "绿"}, {20, 184, 166, "青"}, {37, 99, 235, "蓝"},
            {139, 92, 246, "紫"}, {244, 114, 182, "粉"}, {146, 64, 14, "棕"},
    };
    /** 分类 slug → 风格标签名。 */
    private static final Map<String, String> CATEGORY_STYLE_TAGS = Map.of(
            "anime", "动漫", "3d", "3D", "cg", "CG", "illustration", "插画");

    private final ImageRepository imageRepository;
    private final CategoryRepository categoryRepository;
    private final TagService tagService;
    private final ApplicationEventPublisher events;

    // ── 查询 ──────────────────────────────────────────────────────────────────

    public record AdminImageFilter(
            String q, String status, String visibility, String source,
            Long categoryId, Long tagId, Boolean untagged, Boolean uncategorized,
            Integer page, Integer size) {
    }

    public record AdminImageRowView(
            Long id, String title, String author, Integer width, Integer height, Double ratio,
            String dominantColor, String originalKey, Long categoryId, String categoryName,
            String categorySlug, String source, String externalId, String license,
            String status, String visibility, OffsetDateTime createdAt, OffsetDateTime fetchedAt,
            List<ImageTagInfo> tags) {
    }

    public record AdminImagePage(List<AdminImageRowView> items, long total, int page, int size) {
    }

    public record TagSuggestion(String name, String type, String reason) {
    }

    public record AdminImageDetail(
            Long id, String title, String author, String authorUrl,
            Long categoryId, String categoryName, String categorySlug,
            String mediaType, int width, int height, double ratio, String dominantColor,
            String license, String licenseUrl, String source, String externalId, String sourcePage,
            OffsetDateTime fetchedAt, Map<String, Object> provenance, String originalKey,
            String originalUrl, String contentType, Long fileSize, String sha256,
            Map<String, Object> imageMeta,
            String status, String visibility, Map<String, Object> rightsFlags,
            BigDecimal qualityScore, OffsetDateTime reviewedAt, Long reviewedBy, String rejectReason,
            OffsetDateTime createdAt, List<ImageTagInfo> tags, List<TagSuggestion> suggestions) {
    }

    public record SourceStat(String source, long count) {
    }

    public record AdminImageStats(
            long total, long published, long pending, long rejected, long disabled,
            long privateCount, long untagged, long uncategorized, List<SourceStat> sources) {
    }

    @Transactional(readOnly = true)
    public AdminImagePage page(AdminImageFilter filter) {
        int page = filter.page() == null || filter.page() < 1 ? 1 : filter.page();
        int size = filter.size() == null || filter.size() < 1
                ? DEFAULT_PAGE_SIZE : Math.min(filter.size(), MAX_PAGE_SIZE);
        String status = normalizeStatus(filter.status());
        String visibility = normalizeVisibilityFilter(filter.visibility());
        String q = blankToNull(filter.q());
        String source = blankToNull(filter.source());
        boolean untagged = Boolean.TRUE.equals(filter.untagged());
        boolean uncategorized = Boolean.TRUE.equals(filter.uncategorized());
        long total = imageRepository.countAdminPage(q, status, visibility, source,
                filter.categoryId(), filter.tagId(), untagged, uncategorized);
        List<ImageRepository.AdminImageRow> rows = imageRepository.findAdminPage(q, status, visibility,
                source, filter.categoryId(), filter.tagId(), untagged, uncategorized,
                (page - 1) * size, size);
        Map<Long, List<ImageTagInfo>> tagsByImage = tagService.tagsOfImages(
                rows.stream().map(ImageRepository.AdminImageRow::getId).toList());
        List<AdminImageRowView> items = rows.stream()
                .map(row -> toRowView(row, tagsByImage.getOrDefault(row.getId(), List.of())))
                .toList();
        if (log.isTraceEnabled()) {
            log.trace("管理端图片分页查询: page={} size={} status={} visibility={} hasKeyword={} source={} "
                            + "categoryId={} tagId={} untagged={} uncategorized={} total={}",
                    page, size, status, visibility, q != null, source, filter.categoryId(), filter.tagId(),
                    untagged, uncategorized, total);
        }
        return new AdminImagePage(items, total, page, size);
    }

    @Transactional(readOnly = true)
    public AdminImageDetail detail(Long id) {
        log.trace("管理端查看图片详情: imageId={}", id);
        return toDetail(requireImage(id));
    }

    @Transactional(readOnly = true)
    public AdminImageStats stats() {
        long total = imageRepository.count();
        Map<String, Long> statusCounts = toMap(imageRepository.countByStatus());
        Map<String, Long> visibilityCounts = toMap(imageRepository.countByVisibility());
        List<SourceStat> sources = imageRepository.countBySource().stream()
                .map(row -> new SourceStat(row.getGroupKey(), nullSafe(row.getCount())))
                .toList();
        return new AdminImageStats(
                total,
                statusCounts.getOrDefault(STATUS_PUBLISHED, 0L),
                statusCounts.getOrDefault(STATUS_PENDING, 0L),
                statusCounts.getOrDefault(STATUS_REJECTED, 0L),
                statusCounts.getOrDefault(STATUS_DISABLED, 0L),
                visibilityCounts.getOrDefault(VISIBILITY_PRIVATE, 0L),
                imageRepository.countUntagged(),
                imageRepository.countUncategorized(),
                sources);
    }

    // ── 编辑 ──────────────────────────────────────────────────────────────────

    public record AdminImageCommand(
            String title, Long categoryId, Boolean clearCategory, String visibility,
            String statusAction, String reason, List<String> addTags, List<Long> removeTagIds) {
    }

    @Transactional
    public AdminImageDetail update(Long id, Long actorId, AdminImageCommand command) {
        Image image = requireImage(id);
        applyEditableFields(image, command);
        applyStatusAction(image, actorId, command.statusAction(), command.reason());
        imageRepository.save(image);
        applyTagEdits(image.getId(), command.addTags(), command.removeTagIds());
        log.info("管理端更新图片: imageId={} actorId={}", id, actorId);
        return toDetail(image);
    }

    public record AdminImageBatch(
            List<Long> ids, String q, String status, String visibility, String source,
            Long categoryId, Long tagId, Boolean untagged, Boolean uncategorized,
            String action, String targetVisibility, Long targetCategoryId, Boolean clearCategory,
            List<String> tags, List<Long> tagIds, String reason) {
    }

    public record BatchOutcome(int affected, int failed, List<String> failures, List<String> warnings) {
    }

    @Transactional
    public BatchOutcome batch(Long actorId, AdminImageBatch command) {
        String action = requireBatchAction(command.action());
        ImageVisibility targetVisibility = parseVisibility(command.targetVisibility());
        Long targetCategoryId = resolveBatchCategory(command, action);
        validateBatchPayload(command, action);
        List<Long> ids = resolveBatchIds(command);
        int affected = 0;
        List<String> failures = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (Long id : ids) {
            try {
                Image image = requireImage(id);
                if ("delete".equals(action)) {
                    deleteImage(image, actorId);
                    affected++;
                    continue;
                }
                collectBatchWarnings(image, action, targetVisibility, warnings);
                applyBatchAction(image, actorId, action, command, targetVisibility, targetCategoryId);
                imageRepository.save(image);
                applyBatchTags(image.getId(), action, command);
                affected++;
            } catch (RuntimeException e) {
                if (failures.size() < MAX_FAILURES) {
                    failures.add("#" + id + " " + firstMessage(e));
                }
            }
        }
        log.info("管理端批量操作完成: action={} actorId={} requested={} affected={} failed={} warnings={}",
                action, actorId, ids.size(), affected, ids.size() - affected, warnings.size());
        if (!failures.isEmpty()) {
            log.warn("管理端批量操作存在失败项: action={} failures={}", action, failures);
        }
        return new BatchOutcome(affected, ids.size() - affected, List.copyOf(failures), List.copyOf(warnings));
    }

    /** 公开 / 上架不再阻断，但把权利位与原状态风险收集为提示，返回给管理端展示。 */
    private void collectBatchWarnings(Image image, String action, ImageVisibility targetVisibility,
                                      List<String> warnings) {
        if (warnings.size() >= MAX_FAILURES) {
            return;
        }
        String prefix = "#" + image.getId() + " ";
        if ("setvisibility".equals(action) && targetVisibility == ImageVisibility.PUBLIC
                && !image.isDistributable()
                && image.getVisibility() != ImageVisibility.PUBLIC) {
            warnings.add(prefix + "权利位标记不支持对外分发，仍已设为公开，请确认版权风险");
        }
        if ("publish".equals(action)) {
            if (image.getStatus() != ImageStatus.PENDING_REVIEW) {
                warnings.add(prefix + "原状态为「" + statusLabel(image.getStatus()) + "」，已跳过待审直接上架");
            }
            if (!image.isDistributable()) {
                warnings.add(prefix + "权利位标记不支持对外分发，仍已上架，请确认版权风险");
            }
            if (image.getVisibility() != ImageVisibility.PUBLIC) {
                warnings.add(prefix + "原为私有，上架时已同步设为公开");
            }
        }
    }

    private static String statusLabel(ImageStatus status) {
        return switch (status) {
            case PENDING_REVIEW -> "待审";
            case PUBLISHED -> "已上架";
            case REJECTED -> "已驳回";
            case DISABLED -> "已下架";
            case PRIVATE -> "私有";
        };
    }

    /** 物理删除单张图片：关联行由数据库外键级联清理，原图对象文件由接入层在事务提交后删除。 */
    @Transactional
    public void delete(Long id, Long actorId) {
        Image image = requireImage(id);
        deleteImage(image, actorId);
    }

    private void deleteImage(Image image, Long actorId) {
        String originalKey = image.getOriginalKey();
        imageRepository.delete(image);
        events.publishEvent(new ImageDeletedEvent(image.getId(), originalKey));
        log.info("图片已删除: imageId={}, actorId={}, originalKey={}", image.getId(), actorId, originalKey);
    }

    // ── 内部：写入辅助 ──────────────────────────────────────────────────────────

    private void applyEditableFields(Image image, AdminImageCommand command) {
        if (command.title() != null) {
            try {
                image.editTitle(command.title());
            } catch (IllegalArgumentException | BusinessException e) {
                throw bad(e.getMessage());
            }
        }
        if (Boolean.TRUE.equals(command.clearCategory())) {
            image.assignCategory(null);
        } else if (command.categoryId() != null) {
            image.assignCategory(requireAssignableCategory(command.categoryId()));
        }
        if (command.visibility() != null) {
            applyVisibility(image, command.visibility());
        }
    }

    private void applyVisibility(Image image, String raw) {
        ImageVisibility target = parseVisibility(raw);
        if (target == null) {
            throw bad("visibility 仅支持 public / private");
        }
        try {
            image.changeVisibility(target);
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
    }

    private void applyStatusAction(Image image, Long actorId, String rawAction, String reason) {
        if (rawAction == null || rawAction.isBlank()) {
            return;
        }
        String action = rawAction.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("publish", "reject", "disable", "resubmit").contains(action)) {
            throw bad("不支持的状态操作: " + rawAction);
        }
        try {
            switch (action) {
                case "publish" -> image.publish(actorId);
                case "reject" -> image.reject(actorId, requireReason(reason));
                case "disable" -> image.disable(blankToNull(reason) == null ? "管理员下架" : reason.trim());
                default -> image.resubmit();
            }
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
    }

    private void applyTagEdits(Long imageId, List<String> addTags, List<Long> removeTagIds) {
        if (addTags != null && !addTags.isEmpty()) {
            tagService.attachManual(imageId, addTags);
        }
        if (removeTagIds != null) {
            for (Long tagId : removeTagIds) {
                if (tagId != null) {
                    tagService.detach(imageId, tagId);
                }
            }
        }
    }

    private void applyBatchTags(Long imageId, String action, AdminImageBatch command) {
        if ("addtags".equals(action)) {
            tagService.attachManual(imageId, command.tags());
        } else if ("removetags".equals(action)) {
            for (Long tagId : command.tagIds()) {
                if (tagId != null) {
                    tagService.detach(imageId, tagId);
                }
            }
        }
    }

    private void applyBatchAction(Image image, Long actorId, String action, AdminImageBatch command,
                                  ImageVisibility targetVisibility, Long targetCategoryId) {
        switch (action) {
            case "setvisibility" -> image.changeVisibility(targetVisibility);
            case "setcategory" -> image.assignCategory(targetCategoryId);
            case "addtags", "removetags" -> {
                // 标签在实体保存后处理
            }
            case "publish" -> image.publish(actorId);
            case "reject" -> image.reject(actorId, requireReason(command.reason()));
            case "disable" -> image.disable(blankToNull(command.reason()) == null
                    ? "管理员下架" : command.reason().trim());
            case "resubmit" -> image.resubmit();
            default -> throw bad("不支持的批量操作: " + action);
        }
    }

    private static void validateBatchPayload(AdminImageBatch command, String action) {
        if ("addtags".equals(action) && (command.tags() == null || command.tags().isEmpty())) {
            throw bad("批量加标签必须提供 tags");
        }
        if ("removetags".equals(action) && (command.tagIds() == null || command.tagIds().isEmpty())) {
            throw bad("批量移除标签必须提供 tagIds");
        }
        if ("reject".equals(action) && blankToNull(command.reason()) == null) {
            throw bad("批量驳回必须填写原因");
        }
    }

    private String requireBatchAction(String raw) {
        String action = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("setvisibility", "setcategory", "addtags", "removetags",
                "publish", "reject", "disable", "resubmit", "delete").contains(action)) {
            throw bad("不支持的批量操作: " + raw);
        }
        return action;
    }

    private Long resolveBatchCategory(AdminImageBatch command, String action) {
        if (!"setcategory".equals(action)) {
            return null;
        }
        if (Boolean.TRUE.equals(command.clearCategory())) {
            return null;
        }
        if (command.targetCategoryId() == null) {
            throw bad("批量改分类必须指定 targetCategoryId 或 clearCategory");
        }
        return requireAssignableCategory(command.targetCategoryId());
    }

    private List<Long> resolveBatchIds(AdminImageBatch command) {
        if (command.ids() != null && !command.ids().isEmpty()) {
            return command.ids().stream().filter(java.util.Objects::nonNull).distinct().toList();
        }
        String q = blankToNull(command.q());
        String source = blankToNull(command.source());
        if (q == null && source == null && blankToNull(command.status()) == null
                && blankToNull(command.visibility()) == null && command.categoryId() == null
                && command.tagId() == null && !Boolean.TRUE.equals(command.untagged())
                && !Boolean.TRUE.equals(command.uncategorized())) {
            throw bad("请提供 ids 或至少一个筛选条件（如 source）");
        }
        return imageRepository.findAdminIds(q, normalizeStatus(command.status()),
                normalizeVisibilityFilter(command.visibility()), source, command.categoryId(),
                command.tagId(), Boolean.TRUE.equals(command.untagged()),
                Boolean.TRUE.equals(command.uncategorized()));
    }

    // ── 内部：校验与映射 ────────────────────────────────────────────────────────

    private Image requireImage(Long id) {
        return imageRepository.findById(id)
                .orElseThrow(() -> ContentException.notFound("图片不存在: " + id));
    }

    private Long requireAssignableCategory(Long categoryId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> bad("分类不存在: " + categoryId));
        if (!"active".equals(category.getStatus())) {
            throw bad("分类已停用: " + category.getSlug());
        }
        if (category.getParentId() == null) {
            throw bad("图片只能归入二级分类，不能挂在一级类目: " + category.getName());
        }
        return category.getId();
    }

    private static String requireReason(String reason) {
        String r = blankToNull(reason);
        if (r == null) {
            throw bad("驳回必须填写原因");
        }
        return r;
    }

    private static String normalizeStatus(String raw) {
        String value = blankToNull(raw);
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!STATUSES.contains(lower)) {
            throw bad("不支持的状态: " + raw);
        }
        return lower;
    }

    private static String normalizeVisibilityFilter(String raw) {
        String value = blankToNull(raw);
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!"public".equals(lower) && !VISIBILITY_PRIVATE.equals(lower)) {
            throw bad("visibility 仅支持 public / private");
        }
        return lower;
    }

    private static ImageVisibility parseVisibility(String raw) {
        String value = blankToNull(raw);
        if (value == null) {
            return null;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if ("public".equals(lower)) {
            return ImageVisibility.PUBLIC;
        }
        if (VISIBILITY_PRIVATE.equals(lower)) {
            return ImageVisibility.PRIVATE;
        }
        throw bad("visibility 仅支持 public / private");
    }

    private AdminImageRowView toRowView(ImageRepository.AdminImageRow row, List<ImageTagInfo> tags) {
        Integer width = row.getWidth();
        Integer height = row.getHeight();
        double ratio = (width == null || height == null || width == 0)
                ? 1.0 : Math.round(((double) height / width) * 10000d) / 10000d;
        return new AdminImageRowView(
                row.getId(), row.getTitle(), row.getAuthor(), width, height, ratio,
                row.getDominantColor(), row.getOriginalKey(), row.getCategoryId(),
                row.getCategoryName(), row.getCategorySlug(), row.getSource(), row.getExternalId(),
                row.getLicense(), row.getStatus(), row.getVisibility(),
                toOffset(row.getCreatedAt()), toOffset(row.getFetchedAt()), tags);
    }

    private AdminImageDetail toDetail(Image image) {
        Category category = image.getCategoryId() == null
                ? null : categoryRepository.findById(image.getCategoryId()).orElse(null);
        List<ImageTagInfo> tags = tagService.tagsOfImage(image.getId());
        String categorySlug = category == null ? null : category.getSlug();
        List<TagSuggestion> suggestions = suggestTags(image, categorySlug, tags);
        return new AdminImageDetail(
                image.getId(), image.getTitle(), image.getAuthor(), image.getAuthorUrl(),
                image.getCategoryId(), category == null ? null : category.getName(),
                categorySlug, image.getMediaType(), image.getWidth(), image.getHeight(),
                image.getRatio().doubleValue(), image.getDominantColor(), image.getLicense(),
                image.getLicenseUrl(), image.getSource(), image.getExternalId(), image.getSourcePage(),
                image.getFetchedAt(), image.getProvenance(), image.getOriginalKey(),
                image.getOriginalUrl(), image.getContentType(), image.getFileSize(),
                image.getSha256(), image.getImageMeta(),
                image.getStatus().name().toLowerCase(Locale.ROOT),
                image.getVisibility().name().toLowerCase(Locale.ROOT),
                image.getRightsFlags(), image.getQualityScore(), image.getReviewedAt(),
                image.getReviewedBy(), image.getRejectReason(), image.getCreatedAt(),
                tags, suggestions);
    }

    private static Map<String, Long> toMap(List<ImageRepository.GroupCountRow> rows) {
        Map<String, Long> out = new LinkedHashMap<>();
        for (ImageRepository.GroupCountRow row : rows) {
            out.put(row.getGroupKey(), nullSafe(row.getCount()));
        }
        return out;
    }

    private static long nullSafe(Long value) {
        return value == null ? 0L : value;
    }

    /** native query 的时间列由 Hibernate 投影为 Instant，统一转为 UTC OffsetDateTime 输出。 */
    private static OffsetDateTime toOffset(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    // ── 内部：规则标签建议 ──────────────────────────────────────────────────────

    private List<TagSuggestion> suggestTags(Image image, String categorySlug, List<ImageTagInfo> existing) {
        Set<String> seen = new HashSet<>();
        for (ImageTagInfo tag : existing) {
            seen.add(tag.name().toLowerCase(Locale.ROOT));
        }
        List<TagSuggestion> out = new ArrayList<>();
        colorSuggestion(image.getDominantColor()).ifPresent(s -> addSuggestion(out, seen, s));
        String haystack = image.getTitle() == null ? "" : image.getTitle().toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String[]> entry : TITLE_KEYWORDS.entrySet()) {
            if (out.size() >= MAX_SUGGESTIONS) {
                break;
            }
            if (haystack.contains(entry.getKey())) {
                String type = entry.getValue()[0];
                String name = entry.getValue()[1];
                addSuggestion(out, seen, new TagSuggestion(name, type,
                        "标题包含「" + entry.getKey() + "」"));
            }
        }
        if (out.size() < MAX_SUGGESTIONS && categorySlug != null) {
            String style = CATEGORY_STYLE_TAGS.get(categorySlug);
            if (style != null) {
                addSuggestion(out, seen, new TagSuggestion(style, "style",
                        "分类倾向「" + style + "」"));
            }
        }
        return out;
    }

    private static void addSuggestion(List<TagSuggestion> out, Set<String> seen, TagSuggestion suggestion) {
        if (out.size() >= MAX_SUGGESTIONS) {
            return;
        }
        String key = suggestion.name().toLowerCase(Locale.ROOT);
        if (!seen.add(key)) {
            return;
        }
        out.add(suggestion);
    }

    private static Optional<TagSuggestion> colorSuggestion(String hex) {
        if (hex == null || hex.isBlank()) {
            return Optional.empty();
        }
        String value = hex.trim();
        if (value.startsWith("#")) {
            value = value.substring(1);
        }
        if (value.length() != 6) {
            return Optional.empty();
        }
        int r;
        int g;
        int b;
        try {
            r = Integer.parseInt(value.substring(0, 2), 16);
            g = Integer.parseInt(value.substring(2, 4), 16);
            b = Integer.parseInt(value.substring(4, 6), 16);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        String nearest = null;
        long best = Long.MAX_VALUE;
        for (Object[] color : COLOR_PALETTE) {
            long dist = squared(r, g, b, (int) color[0], (int) color[1], (int) color[2]);
            if (dist < best) {
                best = dist;
                nearest = (String) color[3];
            }
        }
        if (nearest == null) {
            return Optional.empty();
        }
        return Optional.of(new TagSuggestion(nearest, "color",
                "主色 #" + value.toUpperCase(Locale.ROOT) + " 接近「" + nearest + "」"));
    }

    private static long squared(int r, int g, int b, int pr, int pg, int pb) {
        long dr = r - pr;
        long dg = g - pg;
        long db = b - pb;
        return dr * dr + dg * dg + db * db;
    }

    private static Map<String, String[]> titleKeywords() {
        Map<String, String[]> map = new LinkedHashMap<>();
        map.put("动漫", new String[]{"style", "动漫"});
        map.put("anime", new String[]{"style", "动漫"});
        map.put("插画", new String[]{"style", "插画"});
        map.put("illustration", new String[]{"style", "插画"});
        map.put("二次元", new String[]{"style", "动漫"});
        map.put("古风", new String[]{"style", "古风"});
        map.put("国风", new String[]{"style", "国风"});
        map.put("水墨", new String[]{"style", "水墨"});
        map.put("赛博", new String[]{"style", "赛博朋克"});
        map.put("极简", new String[]{"style", "极简"});
        map.put("抽象", new String[]{"style", "抽象"});
        map.put("油画", new String[]{"style", "油画"});
        map.put("水彩", new String[]{"style", "水彩"});
        map.put("3d", new String[]{"style", "3D"});
        map.put("少女", new String[]{"subject", "少女"});
        map.put("女孩", new String[]{"subject", "少女"});
        map.put("girl", new String[]{"subject", "少女"});
        map.put("男孩", new String[]{"subject", "男孩"});
        map.put("猫", new String[]{"subject", "猫"});
        map.put("cat", new String[]{"subject", "猫"});
        map.put("狗", new String[]{"subject", "狗"});
        map.put("樱花", new String[]{"subject", "樱花"});
        map.put("花", new String[]{"subject", "花"});
        map.put("星空", new String[]{"subject", "星空"});
        map.put("月亮", new String[]{"subject", "月亮"});
        map.put("森林", new String[]{"subject", "森林"});
        map.put("山", new String[]{"subject", "山"});
        map.put("海", new String[]{"subject", "海"});
        map.put("城市", new String[]{"subject", "城市"});
        map.put("夜景", new String[]{"subject", "夜景"});
        map.put("建筑", new String[]{"subject", "建筑"});
        map.put("汽车", new String[]{"subject", "汽车"});
        map.put("风景", new String[]{"subject", "风景"});
        map.put("人物", new String[]{"subject", "人物"});
        map.put("雪", new String[]{"subject", "雪"});
        map.put("雨", new String[]{"subject", "雨"});
        map.put("日落", new String[]{"subject", "日落"});
        map.put("宇宙", new String[]{"subject", "宇宙"});
        map.put("星球", new String[]{"subject", "星球"});
        map.put("机械", new String[]{"subject", "机械"});
        map.put("精灵", new String[]{"subject", "精灵"});
        map.put("战士", new String[]{"subject", "战士"});
        map.put("东京", new String[]{"place", "东京"});
        map.put("京都", new String[]{"place", "京都"});
        map.put("巴黎", new String[]{"place", "巴黎"});
        map.put("日本", new String[]{"place", "日本"});
        map.put("纽约", new String[]{"place", "纽约"});
        map.put("伦敦", new String[]{"place", "伦敦"});
        map.put("上海", new String[]{"place", "上海"});
        map.put("北京", new String[]{"place", "北京"});
        // 补充：常见画面词（中英文）与本地素材标题风格词
        map.put("可爱", new String[]{"style", "可爱"});
        map.put("现代", new String[]{"style", "现代"});
        map.put("水彩", new String[]{"style", "水彩"});
        map.put("未来", new String[]{"style", "科幻"});
        map.put("科幻", new String[]{"style", "科幻"});
        map.put("几何", new String[]{"style", "几何"});
        map.put("watercolor", new String[]{"style", "水彩"});
        map.put("illustration", new String[]{"style", "插画"});
        map.put("cyberpunk", new String[]{"style", "赛博朋克"});
        map.put("minimal", new String[]{"style", "极简"});
        map.put("abstract", new String[]{"style", "抽象"});
        map.put("星", new String[]{"subject", "星空"});
        map.put("月", new String[]{"subject", "月亮"});
        map.put("夜", new String[]{"subject", "夜景"});
        map.put("云", new String[]{"subject", "云"});
        map.put("极光", new String[]{"subject", "极光"});
        map.put("城", new String[]{"subject", "城市"});
        map.put("街", new String[]{"subject", "街道"});
        map.put("骑士", new String[]{"subject", "骑士"});
        map.put("龙", new String[]{"subject", "龙"});
        map.put("兔", new String[]{"subject", "兔子"});
        map.put("鸟", new String[]{"subject", "鸟"});
        map.put("树", new String[]{"subject", "树"});
        map.put("starry", new String[]{"subject", "星空"});
        map.put("night", new String[]{"subject", "夜景"});
        map.put("landscape", new String[]{"subject", "风景"});
        map.put("flower", new String[]{"subject", "花"});
        map.put("cat", new String[]{"subject", "猫"});
        map.put("rabbit", new String[]{"subject", "兔子"});
        map.put("bird", new String[]{"subject", "鸟"});
        map.put("tree", new String[]{"subject", "树"});
        map.put("forest", new String[]{"subject", "森林"});
        map.put("mountain", new String[]{"subject", "山"});
        map.put("ocean", new String[]{"subject", "海"});
        map.put("moon", new String[]{"subject", "月亮"});
        map.put("sunset", new String[]{"subject", "日落"});
        map.put("city", new String[]{"subject", "城市"});
        map.put("snow", new String[]{"subject", "雪"});
        map.put("rain", new String[]{"subject", "雨"});
        map.put("robot", new String[]{"subject", "机械"});
        return map;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String firstMessage(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static BusinessException bad(String message) {
        return ContentException.badRequest(message);
    }
}
