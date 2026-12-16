package com.cycads.app.wallora.ingest.adapter.api.builtin;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import com.cycads.app.wallora.ingest.adapter.api.http.StubTransport;

class MetAdapterTest {

    private static final String BASE = "https://met.test/public/collection";
    private static final String SEARCH_URL = BASE + "/v1.1/search?q=landscape&hasImages=true";

    private static final String SEARCH_JSON = """
            {"total": 3, "objectIDs": [101, 102, 103]}
            """;

    private static final String OBJ_NOT_PD = """
            {"objectID": 101, "isPublicDomain": false, "title": "Modern Work",
             "primaryImage": "https://img.test/101.jpg", "objectURL": "https://met.test/art/101"}
            """;

    private static final String OBJ_PD = """
            {"objectID": 102, "isPublicDomain": true, "title": "Landscape",
             "artistDisplayName": "Claude Lorrain", "classification": "Paintings",
             "primaryImage": "https://img.test/102.jpg", "objectURL": "https://met.test/art/102"}
            """;

    @Test
    void discoverFiltersNonPublicDomainAndMissingObjects() {
        StubTransport http = new StubTransport()
                .route(SEARCH_URL, StubTransport.json(SEARCH_JSON))
                .route(BASE + "/v1/objects/101", StubTransport.json(OBJ_NOT_PD))
                .route(BASE + "/v1/objects/102", StubTransport.json(OBJ_PD));
        // 103 未配置路由 → 404，应被跳过而非中断

        MetAdapter adapter = new MetAdapter(http, BASE);
        List<Candidate> out = adapter.discover(new DiscoverRequest("landscape", 3, null));

        assertThat(out).hasSize(1);
        Candidate c = out.get(0);
        assertThat(c.externalId()).isEqualTo("102");
        assertThat(c.ref()).isEqualTo("https://img.test/102.jpg");
        assertThat(c.hints())
                .containsEntry("title", "Landscape")
                .containsEntry("author", "Claude Lorrain")
                .containsEntry("objectType", "Paintings")
                .containsEntry("sourcePage", "https://met.test/art/102");
        // 对象端点必须是 v1，不是 v1.1
        assertThat(http.requested).anyMatch(u -> u.contains("/v1/objects/102"));
        assertThat(http.requested).noneMatch(u -> u.contains("/v1.1/objects/"));
    }

    @Test
    void normalizeGrantsPublicDomainAndReadsDimensions() {
        StubTransport http = new StubTransport();
        MetAdapter adapter = new MetAdapter(http, BASE);
        Candidate c = new Candidate("102", "https://img.test/102.jpg",
                java.util.Map.of("title", "Landscape", "author", "Claude Lorrain"));
        byte[] png = StubTransport.png(600, 900);
        FetchedAsset asset = new FetchedAsset(png, "image/png", "{}");

        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(item.width()).isEqualTo(600);
        assertThat(item.height()).isEqualTo(900);
        assertThat(item.aspectRatio()).isEqualTo(1.5, org.assertj.core.data.Offset.offset(0.001));
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
        assertThat(item.rightsFlags().canModify()).isTrue();
        assertThat(item.license()).contains("CC0");
        assertThat(item.categoryHint()).isEqualTo("art");
    }

    @Test
    void acquireReturnsBytesAndContentType() {
        StubTransport http = new StubTransport();
        MetAdapter adapter = new MetAdapter(http, BASE);
        byte[] png = StubTransport.png(10, 10);
        http.route("https://img.test/102.jpg", StubTransport.image(png, "image/png"));
        Candidate c = new Candidate("102", "https://img.test/102.jpg", java.util.Map.of());

        FetchedAsset asset = adapter.acquire(c);

        assertThat(asset.bytes()).hasSize(png.length);
        assertThat(asset.contentType()).isEqualTo("image/png");
        assertThat(asset.rawMeta()).contains("met").contains("102");
    }
}
