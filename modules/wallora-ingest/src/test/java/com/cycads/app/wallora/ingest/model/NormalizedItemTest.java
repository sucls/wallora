package com.cycads.app.wallora.ingest.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NormalizedItemTest {

    private static NormalizedItem item(int w, int h, String mediaType) {
        return new NormalizedItem("met", "1", "t", "a", "u", w, h, mediaType,
                "CC0", "https://example.com/license", RightsFlags.publicDomain(), null, null, null, null, null);
    }

    @Test
    void computesLongSideAndAspectRatio() {
        NormalizedItem landscape = item(1920, 1080, null);
        assertThat(landscape.longSide()).isEqualTo(1920);
        assertThat(landscape.aspectRatio()).isEqualTo(0.5625);
        assertThat(landscape.mediaType()).isEqualTo("image");
    }

    @Test
    void portraitRatioAboveOne() {
        assertThat(item(1080, 2400, "image").aspectRatio()).isEqualTo(2.2222, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void zeroWidthYieldsZeroRatio() {
        assertThat(item(0, 100, "image").aspectRatio()).isZero();
    }
}
