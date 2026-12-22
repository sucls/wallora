package com.cycads.app.wallora.ingest.config;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.error.IngestException;
import com.cycads.app.wallora.ingest.adapter.api.ApiAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.directory.DirectoryAdapterFactory;
import com.cycads.app.wallora.ingest.adapter.site.SiteAdapterFactory;
import com.cycads.app.wallora.ingest.spi.AdapterDefinitionProvider;
import com.cycads.app.wallora.ingest.spi.IngestAdapter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 单文件图源预设来源（ADR-009）：一个文件定义一个图源，文件名不参与语义，内容即配置。
 *
 * <p>扫描范围：
 * <ol>
 *   <li>内置预设：{@code classpath:ingest/presets/**}（随代码发布）；</li>
 *   <li>外部预设：{@code wallora.ingest.preset-dirs} 配置的目录（递归扫描 {@code .yaml/.yml/.json}，
 *       跳过以 {@code .} 或 {@code _} 开头的文件）。</li>
 * </ol>
 *
 * <p>文件格式：顶层 {@code type: api | html | directory}（{@code html} 与 {@code site} 等价），
 * 其余字段与 {@code sources.config} 完全同构（kebab-case，{@code AdapterConfigParser} 严格解析，
 * 未知键报错）。密钥只允许写 {@code ${ENV}}，在创建适配器时立即解析，缺失即加载失败。
 *
 * <p>合并规则：同级重名（两个内置文件 / 两个外部文件）直接失败；外部预设同名覆盖内置预设。
 * 提供方整体为覆盖型（{@link #overrides()} = true），{@link #order()} = 50：覆盖 YAML / 代码 Bean，
 * 但会被优先级更高的数据库配置（order=100）覆盖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PresetAdapterProvider implements AdapterDefinitionProvider {

    private static final String CLASSPATH_PATTERN = "classpath*:ingest/presets/**/*";
    private static final Set<String> EXTENSIONS = Set.of(".yaml", ".yml", ".json");

    private final DeclarativeSources sources;
    private final AdapterConfigParser configParser;
    private final SiteAdapterFactory siteAdapterFactory;
    private final ApiAdapterFactory apiAdapterFactory;
    private final DirectoryAdapterFactory directoryAdapterFactory;

    @Override
    public String name() {
        return "presets";
    }

    @Override
    public boolean overrides() {
        return true;
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public List<IngestAdapter> adapters() {
        Map<String, IngestAdapter> merged = new LinkedHashMap<>();
        loadClasspath(merged);
        Map<String, IngestAdapter> external = new LinkedHashMap<>();
        for (String dir : sources.presetDirs()) {
            loadDirectory(Path.of(dir).toAbsolutePath().normalize(), external);
        }
        external.forEach((name, adapter) -> {
            if (merged.containsKey(name)) {
                log.info("外部预设覆盖内置预设: {}", name);
            }
            merged.put(name, adapter);
        });
        return new ArrayList<>(merged.values());
    }

    private void loadClasspath(Map<String, IngestAdapter> out) {
        Resource[] resources;
        try {
            resources = new PathMatchingResourcePatternResolver().getResources(CLASSPATH_PATTERN);
        } catch (IOException e) {
            throw new IllegalStateException("扫描内置预设失败: " + e.getMessage(), e);
        }
        List<Resource> files = Arrays.stream(resources)
                .filter(r -> isPresetFile(r.getFilename()))
                .sorted(Comparator.comparing(Resource::getDescription))
                .toList();
        for (Resource resource : files) {
            String label = "内置预设 " + resource.getDescription();
            register(out, build(resource, label), label);
        }
    }

    private void loadDirectory(Path dir, Map<String, IngestAdapter> out) {
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("预设目录不存在或不是目录: " + dir);
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> isPresetFile(p.getFileName().toString()))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("扫描预设目录失败: " + dir + " (" + e.getMessage() + ")", e);
        }
        for (Path file : files) {
            String label = "外部预设 " + file;
            register(out, build(new FileSystemResource(file), label), label);
        }
    }

    private IngestAdapter build(Resource resource, String label) {
        Map<String, Object> raw = readYaml(resource, label);
        Object typeValue = raw.remove("type");
        if (!(typeValue instanceof String type) || type.isBlank()) {
            throw new IllegalStateException(label + " 缺少 type 字段（api / html / directory）");
        }
        try {
            return switch (type.trim().toLowerCase(Locale.ROOT)) {
                case "api" -> apiAdapterFactory.create(configParser.api(raw));
                case "html", "site" -> siteAdapterFactory.create(configParser.site(raw));
                case "directory" -> directoryAdapterFactory.create(configParser.directory(raw));
                default -> throw IngestException.illegalArgument(
                        "未知预设 type: " + type + "（仅支持 api / html / directory）");
            };
        } catch (IllegalArgumentException | BusinessException e) {
            throw new IllegalStateException(label + " 配置不合法: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> readYaml(Resource resource, String label) {
        try (Reader reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            Object loaded = new Yaml(new SafeConstructor(new LoaderOptions())).load(reader);
            if (!(loaded instanceof Map<?, ?> map)) {
                throw IngestException.illegalArgument("文件内容必须是键值映射");
            }
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() != null) {
                    out.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException(label + " 解析失败: " + e.getMessage(), e);
        }
    }

    private static void register(Map<String, IngestAdapter> map, IngestAdapter adapter, String label) {
        IngestAdapter prev = map.putIfAbsent(adapter.sourceKey(), adapter);
        if (prev != null) {
            throw new IllegalStateException("预设名称重复: " + adapter.sourceKey() + "（" + label + "）");
        }
    }

    private static boolean isPresetFile(String filename) {
        if (filename == null || filename.startsWith(".") || filename.startsWith("_")) {
            return false;
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        return EXTENSIONS.stream().anyMatch(lower::endsWith);
    }
}
