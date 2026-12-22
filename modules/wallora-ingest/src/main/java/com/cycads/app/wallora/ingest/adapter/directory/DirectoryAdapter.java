package com.cycads.app.wallora.ingest.adapter.directory;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.model.SyncPolicy;
import com.cycads.app.wallora.ingest.support.ImageDimensions;
import lombok.extern.slf4j.Slf4j;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 本地目录扫描适配器（{@link AdapterType#DIRECTORY}）：扫描配置路径下的图片并交给统一入库管道。
 *
 * <p>约定：
 * <ul>
 *   <li>{@code externalId} 取相对扫描根目录的 POSIX 路径（如 {@code anime/a1.jpg}），
 *       与 {@code source} 组成幂等键，重复扫描/定时调度不会重复入库；重命名会被视为新文件；</li>
 *   <li>不跟随符号链接、跳过隐藏文件/目录与 {@code @eaDir}/{@code __MACOSX}；</li>
 *   <li>单次发现返回全部匹配文件（上限 {@code max-scan}），由管道按批次 {@code limit}
 *       跳过已入库条目后继续处理新文件——因此目录扫到几十万张时不必手工翻页，
 *       重复跑批次或定时调度会从上次未处理的位置继续前进；</li>
 *   <li>元数据顺序：根目录 {@code manifest.json}（按相对路径匹配，覆盖 title/category/tags/author）
 *       → 一级子目录名作分类 slug → 配置 {@code default-category}/{@code tags}/{@code author} →
 *       标题兜底为去扩展名的文件名。</li>
 * </ul>
 */
@Slf4j
public class DirectoryAdapter implements IngestAdapter {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MANIFEST = "manifest.json";
    private static final String CONTEXT_SEP = "/";

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record ManifestEntry(String file, String title, String category, List<String> tags, String author) {
    }

    private final DirectoryProfile profile;
    private final Path root;

    public DirectoryAdapter(DirectoryProfile profile, Path root) {
        this.profile = profile;
        this.root = root;
    }

    @Override
    public String sourceKey() {
        return profile.name();
    }

    @Override
    public AdapterType adapterType() {
        return AdapterType.DIRECTORY;
    }

    @Override
    public Optional<SyncPolicy> syncPolicy() {
        return Optional.ofNullable(profile.sync());
    }

    /** 目录素材视为运营自有/已授权：配置允许时入库即上架；不确定权利请将 redistributable 设为 false。 */
    @Override
    public boolean autoPublish() {
        return profile.publishOnIngest();
    }

    /** 保存配置 / 加载库配置时调用：目录必须存在可读，manifest.json 若存在必须可解析。 */
    public DirectoryAdapter validate() {
        if (!Files.isDirectory(root) || !Files.isReadable(root)) {
            throw IngestException.illegalArgument("扫描目录不存在或不可读: " + root);
        }
        loadManifest();
        return this;
    }

    @Override
    public List<Candidate> discover(DiscoverRequest request) {
        validate();
        Map<String, ManifestEntry> manifest = loadManifest();
        List<Path> files = listImageFiles();
        String query = request == null || request.query() == null ? "" : request.query().trim().toLowerCase(Locale.ROOT);
        log.trace("目录扫描开始: source={} root={} 文件数={} 清单条目={} hasQuery={}",
                profile.name(), root, files.size(), manifest.size(), !query.isEmpty());
        List<Candidate> out = new ArrayList<>();
        for (Path file : files) {
            if (out.size() >= profile.maxScan()) {
                break;
            }
            String relative = relativeOf(file);
            ManifestEntry entry = manifest.get(relative);
            String title = titleOf(file, entry);
            if (!matches(query, relative, title, entry)) {
                continue;
            }
            out.add(new Candidate(externalId(relative), file.toString(), hints(relative, file, title, entry)));
        }
        log.trace("目录扫描完成: source={} root={} 文件数={} 命中候选={} maxScan={}",
                profile.name(), root, files.size(), out.size(), profile.maxScan());
        return out;
    }

    @Override
    public FetchedAsset acquire(Candidate candidate) {
        String relative = candidate.hints().getOrDefault("relative", candidate.externalId());
        Path file = safeResolve(relative);
        if (file == null || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException("扫描文件不存在或越出目录: " + relative);
        }
        try {
            byte[] bytes = Files.readAllBytes(file);
            log.trace("目录文件读取: source={} relative={} bytes={}", profile.name(), relative, bytes.length);
            return new FetchedAsset(bytes, contentType(file), relative);
        } catch (IOException e) {
            log.error("目录文件读取失败: source={} relative={}", profile.name(), relative, e);
            throw new IllegalStateException("读取扫描文件失败: " + relative + " (" + e.getMessage() + ")", e);
        }
    }

    @Override
    public NormalizedItem normalize(Candidate candidate, FetchedAsset asset) {
        ImageDimensions.Size size = ImageDimensions.of(asset.bytes());
        boolean redistributable = profile.distributable();
        RightsFlags flags = new RightsFlags(redistributable, redistributable, redistributable,
                profile.requiresAttribution(), null, null, null);
        String title = candidate.hints().get("title");
        if (title == null || title.isBlank()) {
            title = stripExtension(Path.of(candidate.hints().getOrDefault("relative", candidate.externalId()))
                    .getFileName().toString());
        }
        return NormalizedItem.builder()
                .source(profile.name())
                .externalId(candidate.externalId())
                .title(title)
                .author(candidate.hints().getOrDefault("author", profile.author()))
                .sourcePage(null)
                .width(size.width())
                .height(size.height())
                .mediaType("image")
                .license(profile.license())
                .licenseUrl(profile.licenseUrl())
                .rightsFlags(flags)
                .categoryHint(candidate.hints().get("category"))
                .provenance("{\"via\":\"directory-scan\",\"profile\":\"" + profile.name() + "\"}")
                .tags(splitTags(candidate.hints().get("tags")))
                .build();
    }

    // ------------------------------------------------------------------ discover helpers

    private List<Path> listImageFiles() {
        try (Stream<Path> stream = profile.recursiveScan() ? Files.walk(root) : Files.list(root)) {
            return stream
                    .filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .filter(path -> !isIgnored(root.relativize(path)))
                    .filter(this::extensionAllowed)
                    .sorted(Comparator.comparing(this::relativeOf))
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("扫描目录失败: " + root + " (" + e.getMessage() + ")", e);
        }
    }

    private boolean matches(String query, String relative, String title, ManifestEntry entry) {
        if (query.isEmpty()) {
            return true;
        }
        if (relative.toLowerCase(Locale.ROOT).contains(query)
                || title.toLowerCase(Locale.ROOT).contains(query)) {
            return true;
        }
        if (entry == null || entry.tags() == null) {
            return false;
        }
        return entry.tags().stream().anyMatch(tag -> tag != null && tag.toLowerCase(Locale.ROOT).contains(query));
    }

    private Map<String, String> hints(String relative, Path file, String title, ManifestEntry entry) {
        Map<String, String> hints = new LinkedHashMap<>();
        hints.put("relative", relative);
        hints.put("title", title);
        String category = categoryOf(relative, entry);
        if (category != null) {
            hints.put("category", category);
        }
        String author = (entry != null && entry.author() != null && !entry.author().isBlank())
                ? entry.author().trim() : profile.author();
        hints.put("author", author);
        List<String> tags = new ArrayList<>(profile.tags());
        if (entry != null && entry.tags() != null) {
            entry.tags().stream().filter(t -> t != null && !t.isBlank()).map(String::trim).forEach(tags::add);
        }
        if (!tags.isEmpty()) {
            hints.put("tags", String.join("\n", tags.stream().distinct().toList()));
        }
        return hints;
    }

    private String categoryOf(String relative, ManifestEntry entry) {
        if (entry != null && entry.category() != null && !entry.category().isBlank()) {
            return entry.category().trim().toLowerCase(Locale.ROOT);
        }
        if (profile.folderAsCategory()) {
            int slash = relative.indexOf(CONTEXT_SEP);
            if (slash > 0) {
                String folder = relative.substring(0, slash).trim().toLowerCase(Locale.ROOT);
                if (!folder.isEmpty()) {
                    return folder;
                }
            }
        }
        return profile.defaultCategory();
    }

    private String titleOf(Path file, ManifestEntry entry) {
        if (entry != null && entry.title() != null && !entry.title().isBlank()) {
            return entry.title().trim();
        }
        return stripExtension(file.getFileName().toString());
    }

    private boolean extensionAllowed(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        return profile.extensions().contains(name.substring(dot + 1));
    }

    private static boolean isIgnored(Path relative) {
        for (Path part : relative) {
            String name = part.toString();
            if (name.startsWith(".") || "@eaDir".equals(name) || "__MACOSX".equals(name)) {
                return true;
            }
        }
        return false;
    }

    private Path safeResolve(String relative) {
        try {
            Path resolved = root.resolve(relative).normalize();
            return resolved.startsWith(root) ? resolved : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String relativeOf(Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    // ------------------------------------------------------------------ metadata helpers

    private Map<String, ManifestEntry> loadManifest() {
        Path manifest = root.resolve(MANIFEST);
        if (!Files.isRegularFile(manifest)) {
            return Map.of();
        }
        try {
            ManifestEntry[] entries = JSON.readValue(Files.readString(manifest, StandardCharsets.UTF_8),
                    ManifestEntry[].class);
            Map<String, ManifestEntry> out = new LinkedHashMap<>();
            for (ManifestEntry entry : entries) {
                if (entry != null && entry.file() != null && !entry.file().isBlank()) {
                    out.put(normalizeRelative(entry.file()), entry);
                }
            }
            log.debug("目录清单加载完成: source={} 条目数={}", profile.name(), out.size());
            return out;
        } catch (IOException e) {
            log.warn("目录清单解析失败: source={} manifest={} 原因={}", profile.name(), manifest, e.getMessage());
            throw IngestException.illegalArgument("manifest.json 解析失败（应为条目数组）: " + e.getMessage(), e);
        }
    }

    private static String normalizeRelative(String raw) {
        String value = raw.trim().replace('\\', '/');
        while (value.startsWith("./")) {
            value = value.substring(2);
        }
        return value;
    }

    /** 相对路径超过列宽时退化为稳定摘要，保证 externalId 不超 128 且幂等。 */
    static String externalId(String relative) {
        if (relative.length() <= 120) {
            return relative;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(relative.getBytes(StandardCharsets.UTF_8));
            return "p-" + HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String contentType(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".gif")) {
            return "image/gif";
        }
        return "image/jpeg";
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static List<String> splitTags(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return List.of(raw.split("\n"));
    }
}
