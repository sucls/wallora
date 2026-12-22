package com.cycads.app.wallora.ingest.adapter.directory;

import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.support.SourceKeys;
import com.cycads.app.wallora.ingest.model.SyncPolicy;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 本地目录扫描型适配器的声明式配置（与 YAML / {@code sources.config} 的 kebab-case 键同构）。
 *
 * <p>最简配置只需 {@code {"path": "/srv/wallora/library"}}，其余取以下默认值：
 * <ul>
 *   <li>{@code recursive=true}：递归扫描子目录；{@code extensions=[jpg,jpeg,png,gif]}（JDK 可解码的格式）；</li>
 *   <li>{@code category-from-folder=true}：文件所在的第一级子目录名作为分类 slug；
 *       {@code default-category} 为散落在根目录文件的兜底分类；</li>
 *   <li>元数据：根目录可选 {@code manifest.json}（与本地开发素材同格式）按相对路径覆盖
 *       title / category / tags / author；未列出的文件标题取文件名（去扩展名）、作者取 {@code author}、
 *       标签取本配置的 {@code tags}；</li>
 *   <li>版权：目录视为运营自有或已获授权素材，默认 {@code redistributable=true}、
 *       {@code attribution-required=false}、{@code auto-publish=true}（入库即上架公开）；
 *       如不确定权利，显式设为 {@code redistributable=false} 会用 {@code PRIVATE} 入库且不可上架。</li>
 *   <li>{@code max-scan=5000}：单次扫描读取的相对路径上限，避免误配根目录时一次枚举过多文件；</li>
 *   <li>{@code sync}：写块即参与定时扫描（{@code enabled=false} 可关闭），无需手工点采集。</li>
 * </ul>
 */
public record DirectoryProfile(
        String name,
        String displayName,
        String path,
        Boolean recursive,
        List<String> extensions,
        Boolean categoryFromFolder,
        String defaultCategory,
        List<String> tags,
        String author,
        String license,
        String licenseUrl,
        Boolean redistributable,
        Boolean attributionRequired,
        Boolean autoPublish,
        Integer maxScan,
        SyncPolicy sync
) {

    public static final int DEFAULT_MAX_SCAN = 5000;
    public static final int HARD_MAX_SCAN = 50000;
    public static final String DEFAULT_AUTHOR = "本地素材";
    public static final String DEFAULT_LICENSE = "自有版权或已获授权（本地目录）";

    /** JDK ImageIO 默认能读取文件头得到宽高的格式；不支持的格式入库会失败而非静默跳过。 */
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("jpg", "jpeg", "png", "gif");

    public DirectoryProfile {
        if (!SourceKeys.isValid(name)) {
            throw IngestException.illegalArgument("目录源 name 不合法（小写字母/数字/-/_，2-63 位）: " + name);
        }
        if (path == null || path.isBlank()) {
            throw IngestException.illegalArgument("目录源 " + name + " 缺少 path（服务器上的扫描目录）");
        }
        displayName = (displayName == null || displayName.isBlank()) ? name : displayName.trim();
        path = path.trim();
        recursive = recursive == null ? Boolean.TRUE : recursive;
        extensions = normalizeExtensions(extensions);
        categoryFromFolder = categoryFromFolder == null ? Boolean.TRUE : categoryFromFolder;
        defaultCategory = normalizeSlug(defaultCategory);
        tags = tags == null ? List.of()
                : tags.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).distinct().toList();
        author = (author == null || author.isBlank()) ? DEFAULT_AUTHOR : author.trim();
        license = (license == null || license.isBlank()) ? DEFAULT_LICENSE : license.trim();
        licenseUrl = (licenseUrl == null || licenseUrl.isBlank()) ? null : licenseUrl.trim();
        redistributable = redistributable == null ? Boolean.TRUE : redistributable;
        attributionRequired = attributionRequired == null ? Boolean.FALSE : attributionRequired;
        autoPublish = autoPublish == null ? Boolean.TRUE : autoPublish;
        maxScan = maxScan == null || maxScan <= 0 ? DEFAULT_MAX_SCAN : Math.min(maxScan, HARD_MAX_SCAN);
    }

    public boolean recursiveScan() {
        return Boolean.TRUE.equals(recursive);
    }

    public boolean folderAsCategory() {
        return Boolean.TRUE.equals(categoryFromFolder);
    }

    public boolean distributable() {
        return Boolean.TRUE.equals(redistributable);
    }

    public boolean requiresAttribution() {
        return Boolean.TRUE.equals(attributionRequired);
    }

    public boolean publishOnIngest() {
        return Boolean.TRUE.equals(autoPublish);
    }

    private static List<String> normalizeExtensions(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of("jpg", "jpeg", "png", "gif");
        }
        Set<String> out = new LinkedHashSet<>();
        for (String item : raw) {
            if (item == null || item.isBlank()) {
                continue;
            }
            String ext = item.trim().toLowerCase(Locale.ROOT);
            if (ext.startsWith(".")) {
                ext = ext.substring(1);
            }
            if (!SUPPORTED_EXTENSIONS.contains(ext)) {
                throw IngestException.illegalArgument("extensions 仅支持 jpg/jpeg/png/gif: " + item);
            }
            out.add(ext);
        }
        if (out.isEmpty()) {
            throw IngestException.illegalArgument("extensions 不可为空");
        }
        return new ArrayList<>(out);
    }

    private static String normalizeSlug(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim().toLowerCase(Locale.ROOT);
    }
}
