package com.cycads.app.wallora.ingest.adapter.api.builtin;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import com.cycads.app.wallora.ingest.adapter.api.http.StubTransport;

class NasaAdapterTest {

    private static final String API = "https://nasa.test";
    private static final String ASSETS = "https://assets.test";
    private static final String SEARCH_URL = API + "/search?q=nebula&media_type=image&page_size=2";

    private static final String SEARCH_JSON = """
            {
              "collection": {
                "metadata": {"total_hits": 2},
                "items": [
                  {
                    "data": [{
                      "nasa_id": "PIA14417",
                      "title": "Weighing in on the Dumbbell Nebula",
                      "secondary_creator": "NASA/JPL-Caltech/Harvard-Smithsonian CfA",
                      "center": "JPL",
                      "media_type": "image"
                    }],
                    "links": [
                      {"href": "https://assets.test/image/PIA14417/PIA14417~medium.jpg", "rel": "alternate"},
                      {"href": "https://assets.test/image/PIA14417/PIA14417~orig.jpg", "rel": "canonical"}
                    ]
                  },
                  {
                    "data": [{
                      "nasa_id": "PIA09999",
                      "title": "No Links Item",
                      "photographer": "JPL Photographer",
                      "media_type": "image"
                    }]
                  }
                ]
              }
            }
            """;

    @Test
    void discoverUsesCanonicalOrigAndFallsBackToConstructedAssetUrl() {
        StubTransport http = new StubTransport().route(SEARCH_URL, StubTransport.json(SEARCH_JSON));
        NasaAdapter adapter = new NasaAdapter(http, API, ASSETS);

        List<Candidate> out = adapter.discover(new DiscoverRequest("nebula", 2, null));

        assertThat(out).hasSize(2);
        Candidate first = out.get(0);
        assertThat(first.externalId()).isEqualTo("PIA14417");
        assertThat(first.ref()).isEqualTo("https://assets.test/image/PIA14417/PIA14417~orig.jpg");
        assertThat(first.hints())
                .containsEntry("title", "Weighing in on the Dumbbell Nebula")
                .containsEntry("author", "NASA/JPL-Caltech/Harvard-Smithsonian CfA")
                .containsEntry("sourcePage", "https://images.nasa.gov/details/PIA14417");

        Candidate second = out.get(1);
        assertThat(second.ref()).isEqualTo("https://assets.test/image/PIA09999/PIA09999~orig.jpg");
        assertThat(second.hints()).containsEntry("author", "JPL Photographer");
    }

    @Test
    void acquireFallsBackToLargeWhenOrigIsMissing() {
        StubTransport http = new StubTransport();
        NasaAdapter adapter = new NasaAdapter(http, API, ASSETS);
        Candidate c = new Candidate("PIA00001", "https://assets.test/image/PIA00001/PIA00001~orig.jpg", java.util.Map.of());
        byte[] png = StubTransport.png(640, 360);
        // orig 404（未配置路由），large 存在
        http.route("https://assets.test/image/PIA00001/PIA00001~large.jpg", StubTransport.image(png, "image/png"));

        FetchedAsset asset = adapter.acquire(c);

        assertThat(asset.bytes()).hasSize(png.length);
        assertThat(http.requested).containsExactly(
                "https://assets.test/image/PIA00001/PIA00001~orig.jpg",
                "https://assets.test/image/PIA00001/PIA00001~large.jpg");
    }

    @Test
    void normalizeMarksAttributionRequiredAndAstronomyCategory() {
        StubTransport http = new StubTransport().route(SEARCH_URL, StubTransport.json(SEARCH_JSON));
        NasaAdapter adapter = new NasaAdapter(http, API, ASSETS);
        Candidate c = adapter.discover(new DiscoverRequest("nebula", 2, null)).get(0);
        byte[] png = StubTransport.png(1280, 720);
        FetchedAsset asset = new FetchedAsset(png, "image/png", "{}");

        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(item.width()).isEqualTo(1280);
        assertThat(item.height()).isEqualTo(720);
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
        assertThat(item.rightsFlags().canCommercial()).isTrue();
        assertThat(item.rightsFlags().attributionRequired()).isTrue();
        assertThat(item.categoryHint()).isEqualTo("astronomy");
        assertThat(item.provenance()).contains("NASA");
    }
}
