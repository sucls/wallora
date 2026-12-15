package com.cycads.app.wallora.content.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageTest {

    private static ImageDraft draft() {
        return new ImageDraft("Morning Glory", "Maker", "https://example.com/maker", 1L, "image",
                1920, 1080, "#112233", "CC0", "https://example.com/lic",
                Map.of("canRedistribute", true, "canCommercial", true),
                "met", "485308", "https://example.com/obj/485308",
                OffsetDateTime.now(), null, "images/met/485308/original.jpg", ImageVisibility.PUBLIC);
    }

    @Test
    void createComputesRatioAndDefaultsStatus() {
        Image img = Image.create(draft());
        assertThat(img.getRatio()).isEqualByComparingTo(new BigDecimal("0.5625"));
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PENDING_REVIEW);
        assertThat(img.getAuthor()).isEqualTo("Maker");
        assertThat(img.getRejectReason()).isNull();
    }

    @Test
    void createRejectsMissingRightsFlagsOrInvalidSize() {
        ImageDraft noRights = new ImageDraft("t", null, null, null, null, 100, 200, null, null, null,
                Map.of(), "s", "e", null, OffsetDateTime.now(), null, "k", ImageVisibility.PUBLIC);
        assertThatThrownBy(() -> Image.create(noRights))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("rights_flags");

        ImageDraft zeroWidth = new ImageDraft("t", null, null, null, null, 0, 200, null, null, null,
                Map.of("a", true), "s", "e", null, OffsetDateTime.now(), null, "k", ImageVisibility.PUBLIC);
        assertThatThrownBy(() -> Image.create(zeroWidth))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("宽高");
    }

    @Test
    void publishOnlyFromPending() {
        Image img = Image.create(draft());
        img.publish(7L);
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PUBLISHED);
        assertThat(img.getReviewedBy()).isEqualTo(7L);
        assertThat(img.getReviewedAt()).isNotNull();

        assertThatThrownBy(() -> img.publish(7L))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectRequiresReason() {
        Image img = Image.create(draft());
        assertThatThrownBy(() -> img.reject(9L, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("原因");
        img.reject(9L, "含人物现代摄影");
        assertThat(img.getStatus()).isEqualTo(ImageStatus.REJECTED);
        assertThat(img.getRejectReason()).isEqualTo("含人物现代摄影");
    }

    @Test
    void disableOnlyFromPublished() {
        Image img = Image.create(draft());
        assertThatThrownBy(() -> img.disable("投诉"))
                .isInstanceOf(IllegalStateException.class);
        img.publish(1L);
        img.disable("授权到期");
        assertThat(img.getStatus()).isEqualTo(ImageStatus.DISABLED);
    }

    @Test
    void restrictedRightsForcePrivateAndNeverPublish() {
        ImageDraft restrictedDraft = new ImageDraft("Unsplash ref", "Photographer", null, null, "image",
                4000, 6000, null, "Unsplash License", "https://unsplash.com/license",
                Map.of("canRedistribute", false, "canCommercial", false, "canModify", false),
                "unsplash", "abc123", "https://unsplash.com/photos/abc123",
                OffsetDateTime.now(), null, "images/unsplash/abc123/original.jpg", ImageVisibility.PUBLIC);

        Image img = Image.create(restrictedDraft);

        // 权利位不允许分发：即使调用方传 PUBLIC，也强制降级为 PRIVATE 且直接归档，不进审核队列
        assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PRIVATE);
        assertThat(img.isDistributable()).isFalse();
        assertThatThrownBy(() -> img.publish(1L))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("不得上架");
    }

    @Test
    void explicitPrivateVisibilityAlsoBlocksPublish() {
        ImageDraft privateDraft = new ImageDraft("内部参考", null, null, null, "image",
                1080, 1920, null, null, null,
                Map.of("canRedistribute", true, "canCommercial", true),
                "met", "x1", null, OffsetDateTime.now(), null, "k", ImageVisibility.PRIVATE);

        Image img = Image.create(privateDraft);
        assertThat(img.getVisibility()).isEqualTo(ImageVisibility.PRIVATE);
        assertThat(img.getStatus()).isEqualTo(ImageStatus.PRIVATE);
        assertThatThrownBy(() -> img.publish(1L)).isInstanceOf(IllegalStateException.class);
    }
}
