package com.cycads.app.wallora.dev;

import com.cycads.app.wallora.content.domain.Category;
import com.cycads.app.wallora.content.domain.Image;
import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.content.domain.ImageVisibility;
import com.cycads.app.wallora.content.query.ImageRepository;
import com.cycads.app.wallora.content.service.CategoryService;
import com.cycads.app.wallora.content.service.TagService;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import com.cycads.app.wallora.storage.StorageService;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * 本地开发素材注入：把 {@code data/seed/ai}（用户本地 AI 图包压缩后的子集）导入为
 * 已上架公开图片，用于 portal-web 联调与演示。默认关闭，仅通过
 * {@code WALLORA_SEED_LOCAL_ENABLED=true} 或 {@code wallora.dev.seed.enabled=true} 开启。
 *
 * <p>素材只在本地存在（{@code data/} 已忽略提交），来源记为 {@code local-ai}，
 * 许可标注为本地测试素材。生产环境的正式内容仍必须经审核流上架。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "wallora.dev.seed", name = "enabled", havingValue = "true")
public class LocalSeedRunner implements ApplicationRunner {

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record SeedEntry(String file, String category, String categoryName, String title, List<String> tags) {
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Map<String, String> CATEGORY_NAMES = Map.of(
            "featured", "精选",
            "anime", "动漫",
            "3d", "3D",
            "cg", "CG",
            "modern", "现代",
            "cute", "可爱",
            "costume", "古装",
            "other", "其他");

    private final LocalSeedProperties properties;
    private final StorageService storageService;
    private final ImageRepository imageRepository;
    private final CategoryService categoryService;
    private final TagService tagService;

    @Override
    public void run(ApplicationArguments args) {
        Path root = Paths.get(properties.dir()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            log.warn("本地素材目录不存在，跳过注入: {}", root);
            return;
        }
        List<SeedEntry> entries;
        try {
            entries = loadEntries(root);
        } catch (Exception e) {
            log.error("读取本地素材清单失败: {}", root, e);
            return;
        }
        if (entries.isEmpty()) {
            log.warn("本地素材目录为空，跳过注入: {}", root);
            return;
        }

        Map<String, Integer> categoryOrder = new LinkedHashMap<>();
        int imported = 0;
        int skipped = 0;
        int failed = 0;
        for (SeedEntry entry : entries) {
            try {
                if (imageRepository.existsBySourceAndExternalId(properties.source(), entry.file())) {
                    // 已入库的素材补挂标签（幂等），便于演示标签查询与筛选
                    imageRepository.findBySourceAndExternalId(properties.source(), entry.file())
                            .ifPresent(img -> tagService.attachAuto(img.getId(), tagsFor(entry)));
                    skipped++;
                    continue;
                }
                if (importOne(root, entry, categoryOrder)) {
                    imported++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                failed++;
                log.warn("本地素材导入失败: {} ({})", entry.file(), e.getMessage());
            }
        }
        log.info("本地素材注入完成: imported={}, skipped={}, failed={}, dir={}",
                imported, skipped, failed, root);
    }

    private boolean importOne(Path root, SeedEntry entry, Map<String, Integer> categoryOrder) throws Exception {
        Path file = root.resolve(entry.file()).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            return false;
        }
        byte[] bytes = Files.readAllBytes(file);
        ImageDimensions.Size size = ImageDimensions.of(bytes);

        String slug = entry.category() == null || entry.category().isBlank()
                ? "other"
                : entry.category().trim().toLowerCase(Locale.ROOT);
        String categoryName = entry.categoryName() == null || entry.categoryName().isBlank()
                ? CATEGORY_NAMES.getOrDefault(slug, slug)
                : entry.categoryName();
        int sort = categoryOrder.computeIfAbsent(slug, key -> categoryOrder.size());
        Category category = categoryService.ensure(slug, categoryName, sort);

        String contentType = contentType(entry.file());
        String key = "images/" + properties.source() + "/" + shortHash(bytes) + "/original." + extension(contentType);
        if (!storageService.exists(key)) {
            storageService.put(key, bytes, contentType);
        }

        Map<String, Object> rights = new LinkedHashMap<>();
        rights.put("canCommercial", true);
        rights.put("canRedistribute", true);
        rights.put("canModify", true);
        rights.put("attributionRequired", false);

        String title = entry.title() == null || entry.title().isBlank()
                ? stripExtension(file.getFileName().toString())
                : entry.title().trim();
        ImageDraft draft = ImageDraft.builder()
                .title(title)
                .author("Wallora 本地素材")
                .categoryId(category.getId())
                .mediaType("image")
                .width(size.width())
                .height(size.height())
                .dominantColor(dominantColor(bytes))
                .license("本地测试素材（AI 生成）")
                .licenseUrl(null)
                .rightsFlags(rights)
                .source(properties.source())
                .externalId(entry.file())
                .sourcePage(null)
                .fetchedAt(OffsetDateTime.now())
                .provenance(Map.of("origin", "local-seed", "file", entry.file()))
                .originalKey(key)
                .visibility(ImageVisibility.PUBLIC)
                .build();
        Image image = Image.create(draft);
        image.publish(null);
        Image saved = imageRepository.save(image);
        tagService.attachAuto(saved.getId(), tagsFor(entry));
        return true;
    }

    /** 标签从清单的 tags 读取；未配置时按分类名生成一个 style 标签（本地演示数据用）。 */
    private static List<String> tagsFor(SeedEntry entry) {
        if (entry.tags() != null && !entry.tags().isEmpty()) {
            return entry.tags();
        }
        String slug = entry.category() == null || entry.category().isBlank()
                ? "other"
                : entry.category().trim().toLowerCase(Locale.ROOT);
        String name = entry.categoryName() == null || entry.categoryName().isBlank()
                ? CATEGORY_NAMES.getOrDefault(slug, slug)
                : entry.categoryName();
        return List.of("style:" + name);
    }

    private List<SeedEntry> loadEntries(Path root) throws Exception {
        Path manifest = root.resolve("manifest.json");
        List<SeedEntry> entries = new ArrayList<>();
        if (Files.isRegularFile(manifest)) {
            SeedEntry[] parsed = MAPPER.readValue(Files.readString(manifest, StandardCharsets.UTF_8),
                    SeedEntry[].class);
            for (SeedEntry entry : parsed) {
                if (entry.file() != null && !entry.file().isBlank()) {
                    entries.add(entry);
                }
            }
            return entries;
        }
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                String slug = dir.getFileName().toString();
                try (Stream<Path> files = Files.list(dir)) {
                    List<Path> images = files.filter(Files::isRegularFile)
                            .filter(p -> isImage(p.getFileName().toString()))
                            .sorted()
                            .toList();
                    for (Path image : images) {
                        String relative = root.relativize(image).toString().replace('\\', '/');
                        entries.add(new SeedEntry(relative, slug, CATEGORY_NAMES.getOrDefault(slug, slug),
                                stripExtension(image.getFileName().toString()), null));
                    }
                }
            }
        }
        return entries;
    }

    private static boolean isImage(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                || lower.endsWith(".png") || lower.endsWith(".webp");
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String contentType(String file) {
        String lower = file.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
    }

    private static String shortHash(byte[] bytes) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
        return HexFormat.of().formatHex(digest).substring(0, 16);
    }

    /** 取平均色作为占位背景色，加载前就有接近画面的底色。 */
    private static String dominantColor(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                return null;
            }
            int stepX = Math.max(1, image.getWidth() / 24);
            int stepY = Math.max(1, image.getHeight() / 24);
            long r = 0;
            long g = 0;
            long b = 0;
            int n = 0;
            for (int y = stepY / 2; y < image.getHeight(); y += stepY) {
                for (int x = stepX / 2; x < image.getWidth(); x += stepX) {
                    int rgb = image.getRGB(x, y);
                    r += (rgb >> 16) & 0xFF;
                    g += (rgb >> 8) & 0xFF;
                    b += rgb & 0xFF;
                    n++;
                }
            }
            if (n == 0) {
                return null;
            }
            return String.format("#%02x%02x%02x", r / n, g / n, b / n);
        } catch (Exception e) {
            return null;
        }
    }
}
