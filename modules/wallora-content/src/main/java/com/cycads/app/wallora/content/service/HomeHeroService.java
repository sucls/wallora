package com.cycads.app.wallora.content.service;

import com.cycads.app.wallora.content.error.ContentException;
import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.common.error.ErrorCode;
import com.cycads.app.wallora.content.domain.HomeHeroSlot;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageStatus;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.HomeHeroSlotRepository;
import com.cycads.app.wallora.content.query.ImageCard;
import com.cycads.app.wallora.content.query.ImageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 首屏精选服务：管理端人工配置的首页精选图片，未配置时自动取最新上架。
 *
 * <p>展示规则：
 * <ul>
 *   <li>人工配置优先，按 sort_order 升序展示；公开接口返回全部生效配置（最多 {@link #MAX_ITEMS} 张）；</li>
 *   <li>门户 Web 首屏版式固定 3 个槽位，只取返回列表的前 {@link #PC_SLOTS} 张；APP 首页横向条展示全部；</li>
 *   <li>只允许配置「已上架 + 公开可见」的图片，避免首页出现无法访问的内容；</li>
 *   <li>配置为空时自动回退到最新上架 3 张；生效图片不足 3 张时用最新上架补齐，保持 PC 版式稳定。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeHeroService {

    /** 门户 Web 首屏固定展示的槽位数（只取列表前 3 张），也是生效图片不足时的自动补齐下限。 */
    public static final int PC_SLOTS = 3;

    /** 首屏精选允许配置的最大图片数（APP 首页横向展示全部，PC 只取前 {@link #PC_SLOTS} 张）。 */
    public static final int MAX_ITEMS = 10;

    private final HomeHeroSlotRepository slotRepository;
    private final ImageRepository imageRepository;

    /** 主视觉条目（含管理端需要查看的状态、可见性；控制器负责签发访问 URL）。 */
    public record HomeHeroItem(
            Long id,
            String title,
            String author,
            Integer width,
            Integer height,
            String dominantColor,
            Long categoryId,
            String originalKey,
            String status,
            String visibility
    ) {
    }

    /** 管理端配置视图：auto=true 表示当前未人工配置，items 为自动生效的最新上架预览。 */
    public record HomeHeroConfig(boolean auto, List<HomeHeroItem> items) {
    }

    /** 公开端主视觉列表：返回全部生效配置（最多 {@link #MAX_ITEMS} 张），只含已上架 + 公开可见；不足 3 张时补齐到 3 张。 */
    @Transactional(readOnly = true)
    public List<HomeHeroItem> publicHero() {
        List<HomeHeroItem> configured = loadConfigured().stream()
                .filter(HomeHeroService::isPubliclyVisible)
                .toList();
        Set<Long> used = new HashSet<>();
        List<HomeHeroItem> result = new ArrayList<>();
        for (HomeHeroItem item : configured) {
            if (result.size() >= MAX_ITEMS) {
                break;
            }
            if (used.add(item.id())) {
                result.add(item);
            }
        }
        if (result.size() < PC_SLOTS) {
            for (ImageCard card : imageRepository.findPageByKeyset(
                    null, null, null, Long.MAX_VALUE, PC_SLOTS + used.size())) {
                if (result.size() >= PC_SLOTS) {
                    break;
                }
                if (used.add(card.getId())) {
                    result.add(fromCard(card));
                }
            }
        }
        if (log.isTraceEnabled()) {
            log.trace("公开首屏精选查询: 配置生效={} 返回={} ids={}", configured.size(), result.size(),
                    result.stream().map(HomeHeroItem::id).toList());
        }
        return result;
    }

    /** 管理端读取配置（自动模式下返回最新上架 3 张作为预览）。 */
    @Transactional(readOnly = true)
    public HomeHeroConfig adminConfig() {
        List<HomeHeroItem> configured = loadConfigured();
        if (configured.isEmpty()) {
            return new HomeHeroConfig(true, latestPublic(Set.of()));
        }
        return new HomeHeroConfig(false, configured);
    }

    /**
     * 保存人工配置。传空列表表示清空配置、恢复自动模式。
     *
     * @param imageIds 按展示顺序排列的图片 ID，最多 {@link #MAX_ITEMS} 张，不可重复
     */
    @Transactional
    public HomeHeroConfig save(List<Long> imageIds) {
        List<Long> normalized = normalize(imageIds);
        List<HomeHeroSlot> slots = new ArrayList<>();
        int order = 0;
        for (Long imageId : normalized) {
            Image image = imageRepository.findById(imageId)
                    .orElseThrow(() -> ContentException.badRequest("图片不存在: " + imageId));
            if (image.getStatus() != ImageStatus.PUBLISHED
                    || image.getVisibility() != ImageVisibility.PUBLIC) {
                throw ContentException.badRequest("只能选择已上架且公开可见的图片：" + image.getTitle());
            }
            slots.add(HomeHeroSlot.create(imageId, order++));
        }
        // 先物理删除旧槽位再插入，避免同主键“先插后删”的约束冲突
        slotRepository.deleteAllInBatch();
        slotRepository.flush();
        if (!slots.isEmpty()) {
            slotRepository.saveAll(slots);
            slotRepository.flush();
        }
        log.info("保存首屏精选配置: 数量={} ids={}", normalized.size(), normalized);
        return adminConfig();
    }

    private static List<Long> normalize(List<Long> imageIds) {
        if (imageIds == null || imageIds.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : imageIds) {
            if (id == null) {
                throw ContentException.badRequest("图片 ID 不可为空");
            }
            if (!unique.add(id)) {
                throw ContentException.badRequest("首屏精选图片不可重复: " + id);
            }
        }
        if (unique.size() > MAX_ITEMS) {
            throw ContentException.badRequest("首屏精选最多配置 " + MAX_ITEMS + " 张图片");
        }
        return List.copyOf(unique);
    }

    private List<HomeHeroItem> loadConfigured() {
        List<HomeHeroSlot> slots = slotRepository.findAllByOrderBySortOrderAsc();
        if (slots.isEmpty()) {
            return List.of();
        }
        List<HomeHeroItem> items = new ArrayList<>();
        for (HomeHeroSlot slot : slots) {
            imageRepository.findById(slot.getImageId()).ifPresent(image -> items.add(fromImage(image)));
        }
        return items;
    }

    private List<HomeHeroItem> latestPublic(Set<Long> excluded) {
        int fetch = PC_SLOTS + excluded.size();
        List<ImageCard> rows = imageRepository.findPageByKeyset(null, null, null, Long.MAX_VALUE, fetch);
        List<HomeHeroItem> result = new ArrayList<>();
        Set<Long> used = new HashSet<>(excluded);
        for (ImageCard card : rows) {
            if (result.size() >= PC_SLOTS) {
                break;
            }
            if (used.add(card.getId())) {
                result.add(fromCard(card));
            }
        }
        return result;
    }

    private static boolean isPubliclyVisible(HomeHeroItem item) {
        return ImageStatus.PUBLISHED.name().toLowerCase(Locale.ROOT).equals(item.status())
                && ImageVisibility.PUBLIC.name().toLowerCase(Locale.ROOT).equals(item.visibility());
    }

    private static HomeHeroItem fromImage(Image image) {
        return new HomeHeroItem(
                image.getId(),
                image.getTitle(),
                image.getAuthor(),
                image.getWidth(),
                image.getHeight(),
                image.getDominantColor(),
                image.getCategoryId(),
                image.getOriginalKey(),
                image.getStatus().name().toLowerCase(Locale.ROOT),
                image.getVisibility().name().toLowerCase(Locale.ROOT));
    }

    private static HomeHeroItem fromCard(ImageCard card) {
        return new HomeHeroItem(
                card.getId(),
                card.getTitle(),
                card.getAuthor(),
                card.getWidth(),
                card.getHeight(),
                card.getDominantColor(),
                card.getCategoryId(),
                card.getOriginalKey(),
                ImageStatus.PUBLISHED.name().toLowerCase(Locale.ROOT),
                ImageVisibility.PUBLIC.name().toLowerCase(Locale.ROOT));
    }
}
