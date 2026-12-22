package com.cycads.app.wallora.pipeline.service.mapping;

import com.cycads.app.wallora.content.domain.ImageDraft;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import com.cycads.app.wallora.ingest.model.RightsFlags;
import com.cycads.app.wallora.ingest.support.ImageMetadataExtractor;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.OffsetDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ImageDraftMapperTest {

    private final ImageDraftMapper mapper = Mappers.getMapper(ImageDraftMapper.class);

    @Test
    void mapsContractFieldsAndNullTitleFallsBackToUntitled() {
        NormalizedItem item = NormalizedItem.builder()
                .source("met")
                .externalId("102")
                .title(null)
                .author("Claude Lorrain")
                .sourcePage("https://met.test/art/102")
                .width(1500)
                .height(2500)
                .license("CC0")
                .licenseUrl("https://license.test")
                .rightsFlags(RightsFlags.publicDomain())
                .provenance("{\"via\":\"api\"}")
                .build();
        OffsetDateTime now = OffsetDateTime.now();

        ImageDraft draft = mapper.toDraft(item, "images/met/102/original.jpg", now);

        assertThat(draft.title()).isEqualTo("Untitled");
        assertThat(draft.author()).isEqualTo("Claude Lorrain");
        assertThat(draft.source()).isEqualTo("met");
        assertThat(draft.externalId()).isEqualTo("102");
        assertThat(draft.sourcePage()).isEqualTo("https://met.test/art/102");
        assertThat(draft.width()).isEqualTo(1500);
        assertThat(draft.height()).isEqualTo(2500);
        assertThat(draft.mediaType()).isEqualTo("image");
        assertThat(draft.license()).isEqualTo("CC0");
        assertThat(draft.licenseUrl()).isEqualTo("https://license.test");
        assertThat(draft.originalKey()).isEqualTo("images/met/102/original.jpg");
        assertThat(draft.fetchedAt()).isEqualTo(now);
        assertThat(draft.provenance()).containsEntry("via", "api");
        assertThat(draft.visibility()).isNull();
        assertThat(draft.rightsFlags())
                .containsEntry("canCommercial", true)
                .containsEntry("canRedistribute", true);
    }

    @Test
    void mapsCategoryIdAndTags() {
        NormalizedItem item = NormalizedItem.builder()
                .source("unsplash")
                .externalId("abc")
                .title("Wall")
                .width(1080)
                .height(1920)
                .rightsFlags(RightsFlags.restricted())
                .tags(java.util.List.of("style:极简", "color:蓝色"))
                .build();

        ImageDraft draft = mapper.toDraft(item, "k", OffsetDateTime.now(), 7L);

        assertThat(draft.categoryId()).isEqualTo(7L);
        assertThat(mapper.snapshot(item)).containsEntry("tags", java.util.List.of("style:极简", "color:蓝色"));
    }

    @Test
    void nonJsonProvenanceIsKeptAsRaw() {
        NormalizedItem item = NormalizedItem.builder()
                .source("site")
                .externalId("x")
                .title("T")
                .width(10)
                .height(10)
                .rightsFlags(RightsFlags.restricted())
                .provenance("not-json")
                .build();

        ImageDraft draft = mapper.toDraft(item, "k", OffsetDateTime.now());

        assertThat(draft.provenance()).containsEntry("raw", "not-json");
        assertThat(draft.rightsFlags())
                .containsEntry("canRedistribute", false)
                .containsEntry("attributionRequired", true);
    }

    @Test
    void snapshotContainsContractFieldsAndRightsFlags() {
        NormalizedItem item = NormalizedItem.builder()
                .source("nasa")
                .externalId("PIA1")
                .title("Nebula")
                .width(2000)
                .height(2000)
                .rightsFlags(RightsFlags.publicDomain())
                .categoryHint("astronomy")
                .build();

        Map<String, Object> snapshot = mapper.snapshot(item);

        assertThat(snapshot)
                .containsEntry("source", "nasa")
                .containsEntry("externalId", "PIA1")
                .containsEntry("width", 2000)
                .containsEntry("categoryHint", "astronomy");
        assertThat(snapshot.get("rightsFlags")).isInstanceOf(Map.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void extraMergesIntoProvenanceRemoteAndAssetInfoMapsToMetadataColumns() {
        NormalizedItem item = NormalizedItem.builder()
                .source("tieba")
                .externalId("post-1#0")
                .title("帖子图")
                .width(1080)
                .height(1920)
                .rightsFlags(RightsFlags.restricted())
                .provenance("{\"via\":\"site-html\",\"profile\":\"tieba\"}")
                .originalUrl("https://imgsa.baidu.com/forum/x.jpg")
                .extra(Map.of("floor", 12, "likes", 33))
                .build();
        ImageMetadataExtractor.AssetInfo asset = new ImageMetadataExtractor.AssetInfo(
                "image/jpeg", 1234L, "a".repeat(64), "jpeg", Map.of("format", "jpeg"));

        ImageDraft draft = mapper.toDraft(item, "k", OffsetDateTime.now(), null, asset);

        assertThat(draft.provenance()).containsEntry("via", "site-html");
        assertThat(draft.provenance().get("remote")).isInstanceOf(Map.class);
        assertThat((Map<String, Object>) draft.provenance().get("remote"))
                .containsEntry("floor", 12).containsEntry("likes", 33);
        assertThat(draft.originalUrl()).isEqualTo("https://imgsa.baidu.com/forum/x.jpg");
        assertThat(draft.contentType()).isEqualTo("image/jpeg");
        assertThat(draft.fileSize()).isEqualTo(1234L);
        assertThat(draft.sha256()).isEqualTo("a".repeat(64));
        assertThat(draft.imageMeta()).containsEntry("format", "jpeg");
        assertThat(mapper.snapshot(item))
                .containsEntry("originalUrl", "https://imgsa.baidu.com/forum/x.jpg")
                .containsKey("extra");
    }
}
