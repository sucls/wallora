package com.cycads.app.wallora.ingest.adapter.directory;

import com.cycads.app.wallora.common.error.BusinessException;
import com.cycads.app.wallora.ingest.config.AdapterConfigParser;
import com.cycads.app.wallora.ingest.spi.AdapterType;
import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DirectoryAdapterTest {

    private final AdapterConfigParser parser = new AdapterConfigParser();
    private final DirectoryAdapterFactory factory = new DirectoryAdapterFactory();

    @TempDir
    Path tempDir;

    private static byte[] png(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private DirectoryAdapter adapter(Map<String, Object> config) {
        DirectoryProfile profile = parser.directory(config);
        return factory.create(profile);
    }

    private Map<String, Object> baseConfig() {
        Map<String, Object> config = new HashMap<>();
        config.put("name", "local-library");
        config.put("path", tempDir.toString());
        return config;
    }

    private Path write(String relative, byte[] bytes) throws IOException {
        Path file = tempDir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
        return file;
    }

    @Test
    void discoversFilesWithFolderAndManifestMetadataAndFiltersHiddenOrUnsupported() throws Exception {
        byte[] image = png(64, 96);
        write("anime/a1.png", image);
        write("cover.png", image);
        write(".hidden.png", image);
        write(".git/ignored.png", image);
        write("notes.txt", "not an image".getBytes(StandardCharsets.UTF_8));
        Files.writeString(tempDir.resolve("manifest.json"), """
                [
                  {"file": "anime/a1.png", "title": "星海旅人", "category": "anime",
                   "tags": ["style:动漫", "subject:少女"], "author": "画师A"},
                  {"file": "./cover.png", "title": "封面图", "tags": ["color:blue"]}
                ]
                """, StandardCharsets.UTF_8);

        Map<String, Object> config = baseConfig();
        config.put("default-category", "featured");
        config.put("tags", List.of("style:插画"));
        DirectoryAdapter directory = adapter(config);

        assertThat(directory.sourceKey()).isEqualTo("local-library");
        assertThat(directory.adapterType()).isEqualTo(AdapterType.DIRECTORY);
        assertThat(directory.autoPublish()).isTrue();

        List<Candidate> candidates = directory.discover(new DiscoverRequest("", 20, null));

        assertThat(candidates).extracting(Candidate::externalId)
                .containsExactly("anime/a1.png", "cover.png");
        Candidate first = candidates.get(0);
        assertThat(first.hints()).containsEntry("title", "星海旅人")
                .containsEntry("category", "anime")
                .containsEntry("author", "画师A")
                .containsEntry("tags", "style:插画\nstyle:动漫\nsubject:少女");

        FetchedAsset asset = directory.acquire(first);
        assertThat(asset.contentType()).isEqualTo("image/png");
        assertThat(asset.bytes()).isEqualTo(image);

        NormalizedItem item = directory.normalize(first, asset);
        assertThat(item.source()).isEqualTo("local-library");
        assertThat(item.externalId()).isEqualTo("anime/a1.png");
        assertThat(item.title()).isEqualTo("星海旅人");
        assertThat(item.author()).isEqualTo("画师A");
        assertThat(item.width()).isEqualTo(64);
        assertThat(item.height()).isEqualTo(96);
        assertThat(item.categoryHint()).isEqualTo("anime");
        assertThat(item.license()).isEqualTo("自有版权或已获授权（本地目录）");
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
        assertThat(item.rightsFlags().attributionRequired()).isFalse();
        assertThat(item.tags()).containsExactly("style:插画", "style:动漫", "subject:少女");
        assertThat(item.provenance()).contains("directory-scan");

        Candidate second = candidates.get(1);
        assertThat(second.hints()).containsEntry("title", "封面图")
                .containsEntry("category", "featured")
                .containsEntry("author", "本地素材");
        NormalizedItem secondItem = directory.normalize(second, directory.acquire(second));
        assertThat(secondItem.categoryHint()).isEqualTo("featured");
        assertThat(secondItem.tags()).containsExactly("style:插画", "color:blue");
    }

    @Test
    void fallsBackToFilenameAndFolderWhenNoManifest() throws Exception {
        write("anime/wallpaper-01.png", png(32, 48));
        DirectoryAdapter directory = adapter(baseConfig());

        List<Candidate> candidates = directory.discover(new DiscoverRequest("", 20, null));

        assertThat(candidates).singleElement().satisfies(candidate -> {
            assertThat(candidate.externalId()).isEqualTo("anime/wallpaper-01.png");
            assertThat(candidate.hints()).containsEntry("title", "wallpaper-01")
                    .containsEntry("category", "anime");
        });
    }

    @Test
    void queryFiltersByRelativePathManifestTitleAndTags() throws Exception {
        write("anime/a1.png", png(32, 48));
        write("wallpapers/b2.png", png(32, 48));
        Files.writeString(tempDir.resolve("manifest.json"), """
                [{"file": "wallpapers/b2.png", "title": "星空", "tags": ["subject:nebula"]}]
                """, StandardCharsets.UTF_8);
        DirectoryAdapter directory = adapter(baseConfig());

        assertThat(directory.discover(new DiscoverRequest("星", 20, null)))
                .extracting(Candidate::externalId).containsExactly("wallpapers/b2.png");
        assertThat(directory.discover(new DiscoverRequest("anime", 20, null)))
                .extracting(Candidate::externalId).containsExactly("anime/a1.png");
        assertThat(directory.discover(new DiscoverRequest("nebula", 20, null)))
                .extracting(Candidate::externalId).containsExactly("wallpapers/b2.png");
    }

    @Test
    void supportsNonRecursiveScanAndRestrictedRights() throws Exception {
        write("top.png", png(32, 48));
        write("nested/deep.png", png(32, 48));
        Map<String, Object> config = baseConfig();
        config.put("recursive", false);
        config.put("redistributable", false);
        config.put("auto-publish", false);
        DirectoryAdapter directory = adapter(config);

        List<Candidate> candidates = directory.discover(new DiscoverRequest("", 20, null));

        assertThat(candidates).extracting(Candidate::externalId).containsExactly("top.png");
        assertThat(directory.autoPublish()).isFalse();
        NormalizedItem item = directory.normalize(candidates.get(0), directory.acquire(candidates.get(0)));
        assertThat(item.rightsFlags().canRedistribute()).isFalse();
        assertThat(item.rightsFlags().canCommercial()).isFalse();
    }

    @Test
    void rejectsMissingDirectoryMalformedManifestAndUnsupportedExtension() throws Exception {
        Map<String, Object> missingDir = baseConfig();
        missingDir.put("path", tempDir.resolve("not-exists").toString());
        assertThatThrownBy(() -> adapter(missingDir))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("目录不存在");

        Map<String, Object> badExt = baseConfig();
        badExt.put("extensions", List.of("webp"));
        assertThatThrownBy(() -> parser.directory(badExt))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("extensions");

        Files.writeString(tempDir.resolve("manifest.json"), "{not-an-array}", StandardCharsets.UTF_8);
        assertThatThrownBy(() -> adapter(baseConfig()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("manifest.json");
    }

    @Test
    void parsesMinimalConfigWithDefaults() {
        DirectoryProfile profile = parser.directory(Map.of("name", "minimal-dir", "path", "/tmp/library"));

        assertThat(profile.displayName()).isEqualTo("minimal-dir");
        assertThat(profile.recursiveScan()).isTrue();
        assertThat(profile.extensions()).containsExactly("jpg", "jpeg", "png", "gif");
        assertThat(profile.folderAsCategory()).isTrue();
        assertThat(profile.tags()).isEmpty();
        assertThat(profile.author()).isEqualTo("本地素材");
        assertThat(profile.distributable()).isTrue();
        assertThat(profile.publishOnIngest()).isTrue();
        assertThat(profile.maxScan()).isEqualTo(DirectoryProfile.DEFAULT_MAX_SCAN);
        assertThat(profile.sync()).isNull();
    }

    @Test
    void rejectsConfigWithUnknownKeyOrMissingName() {
        assertThatThrownBy(() -> parser.directory(Map.of("path", "/tmp/library")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("name");
        assertThatThrownBy(() -> parser.directory(Map.of("name", "dir-x", "path", "/tmp/lib", "unknown", 1)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("unknown");
    }
}
