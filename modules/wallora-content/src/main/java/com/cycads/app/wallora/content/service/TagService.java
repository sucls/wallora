package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.ImageTag;
import com.cycads.app.wallora.content.domain.Tag;
import com.cycads.app.wallora.content.query.ImageTagRepository;
import com.cycads.app.wallora.content.query.TagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 标签服务：标签列表计数、图片标签查询、采集入库打标，以及管理端标签维护与人工打标。
 *
 * <p>入库格式（{@code NormalizedItem.tags}）：{@code "type:name"}（type ∈ style/subject/color/place），
 * 未带类型前缀时默认 {@code subject}；同名标签按 (name, type) 复用，图片关联幂等写入。
 *
 * <p>标签是受控词表：类型只能是 style/subject/color/place，避免自由文本演化成大量同义词。
 */
@Service
@RequiredArgsConstructor
public class TagService {

    public record TagView(Long id, String name, String type, long imageCount) {
    }

    /** 管理端标签视图（计数覆盖全部图片，含未上架与私有）。 */
    public record AdminTagView(Long id, String name, String type, long imageCount) {
    }

    private final TagRepository tagRepository;
    private final ImageTagRepository imageTagRepository;

    @Transactional(readOnly = true)
    public List<TagView> listWithCounts() {
        return tagRepository.findWithPublishedCounts().stream()
                .map(v -> new TagView(v.getId(), v.getName(), v.getType(),
                        v.getImageCount() == null ? 0L : v.getImageCount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ImageTagInfo> tagsOfImage(Long imageId) {
        return tagRepository.findRefsByImageId(imageId).stream()
                .map(v -> new ImageTagInfo(v.getId(), v.getName(), v.getType()))
                .toList();
    }

    /** 批量取多张图片的标签，按图片 ID 分组。 */
    @Transactional(readOnly = true)
    public Map<Long, List<ImageTagInfo>> tagsOfImages(List<Long> imageIds) {
        if (imageIds == null || imageIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ImageTagInfo>> grouped = new LinkedHashMap<>();
        for (TagRepository.ImageTagRow row : tagRepository.findRefsByImageIds(imageIds)) {
            grouped.computeIfAbsent(row.getImageId(), k -> new ArrayList<>())
                    .add(new ImageTagInfo(row.getId(), row.getName(), row.getType()));
        }
        return grouped;
    }

    /** 管道入库时写入标签：自动创建缺失的受控标签，已存在的标签直接复用。 */
    @Transactional
    public void attachAuto(Long imageId, List<String> rawTags) {
        attach(imageId, rawTags, "auto");
    }

    /** 人工打标（管理端）：与自动标签同样的受控词表，来源记为 {@code manual}。 */
    @Transactional
    public void attachManual(Long imageId, List<String> rawTags) {
        attach(imageId, rawTags, "manual");
    }

    /** 移除图片的某个标签关联（标签本体保留，供其他图片继续使用）。 */
    @Transactional
    public void detach(Long imageId, Long tagId) {
        if (imageId == null || tagId == null) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "imageId 与 tagId 不可为空");
        }
        imageTagRepository.deleteByImageIdAndTagId(imageId, tagId);
    }

    // ── 管理端标签维护 ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<AdminTagView> adminList(String type, String keyword) {
        String typeFilter = type == null || type.isBlank() ? null : type.trim().toLowerCase(Locale.ROOT);
        String kw = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        return tagRepository.findWithAdminCounts().stream()
                .filter(v -> typeFilter == null || typeFilter.equals(v.getType()))
                .filter(v -> kw == null || v.getName().toLowerCase(Locale.ROOT).contains(kw))
                .map(v -> new AdminTagView(v.getId(), v.getName(), v.getType(),
                        v.getImageCount() == null ? 0L : v.getImageCount()))
                .toList();
    }

    @Transactional
    public AdminTagView create(String name, String type) {
        Tag tag;
        try {
            tag = Tag.create(name, type, null);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        if (tagRepository.findByNameAndType(tag.getName(), tag.getType()).isPresent()) {
            throw bad("同名同类型标签已存在: " + tag.getType() + ":" + tag.getName());
        }
        Tag saved = tagRepository.save(tag);
        return new AdminTagView(saved.getId(), saved.getName(), saved.getType(), 0L);
    }

    @Transactional
    public AdminTagView update(Long id, String name, String type) {
        Tag tag = tagRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "标签不存在: " + id));
        Tag candidate;
        try {
            candidate = Tag.create(name, type, null);
        } catch (IllegalArgumentException e) {
            throw bad(e.getMessage());
        }
        tagRepository.findByNameAndType(candidate.getName(), candidate.getType())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw bad("同名同类型标签已存在: " + other.getType() + ":" + other.getName());
                });
        tag.update(name, type);
        Tag saved = tagRepository.save(tag);
        long count = tagRepository.findWithAdminCounts().stream()
                .filter(v -> saved.getId().equals(v.getId()))
                .mapToLong(v -> v.getImageCount() == null ? 0L : v.getImageCount())
                .findFirst()
                .orElse(0L);
        return new AdminTagView(saved.getId(), saved.getName(), saved.getType(), count);
    }

    @Transactional
    public void delete(Long id) {
        Tag tag = tagRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "标签不存在: " + id));
        imageTagRepository.deleteByTagId(id);
        tagRepository.delete(tag);
    }

    private void attach(Long imageId, List<String> rawTags, String origin) {
        if (imageId == null || rawTags == null || rawTags.isEmpty()) {
            return;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : rawTags) {
            Parsed p = parse(raw);
            if (p == null || !seen.add(p.type() + ":" + p.name())) {
                continue;
            }
            Tag tag = ensureTag(p.name(), p.type());
            if (!imageTagRepository.existsByImageIdAndTagId(imageId, tag.getId())) {
                imageTagRepository.save(ImageTag.create(imageId, tag.getId(), origin));
            }
        }
    }

    private Tag ensureTag(String name, String type) {
        return tagRepository.findByNameAndType(name, type)
                .orElseGet(() -> tagRepository.save(Tag.create(name, type, null)));
    }

    private static Parsed parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim();
        String type = "subject";
        String name = value;
        int colon = value.indexOf(':');
        if (colon > 0) {
            String prefix = value.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (Tag.TYPES.contains(prefix)) {
                type = prefix;
                name = value.substring(colon + 1).trim();
            }
        }
        if (name.isEmpty()) {
            return null;
        }
        if (name.length() > 64) {
            name = name.substring(0, 64);
        }
        return new Parsed(type, name);
    }

    private record Parsed(String type, String name) {
    }

    private static BusinessException bad(String message) {
        return new BusinessException(ErrorCode.BAD_REQUEST, message);
    }
}
