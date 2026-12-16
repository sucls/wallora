package com.cycads.app.wallora.ingest.adapter.api.builtin;

import com.cycads.app.wallora.ingest.model.Candidate;
import com.cycads.app.wallora.ingest.model.DiscoverRequest;
import com.cycads.app.wallora.ingest.model.FetchedAsset;
import com.cycads.app.wallora.ingest.model.NormalizedItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import com.cycads.app.wallora.ingest.adapter.api.http.StubTransport;

class ClevelandAdapterTest {

    private static final String BASE = "https://cma.test/api";
    private static final String SEARCH_URL = BASE + "/artworks/?q=landscape&cc0=1&has_image=1&limit=2";

    private static final String SEARCH_JSON = """
            {
              "info": {"total": 2},
              "data": [
                {
                  "id": 147016,
                  "title": "Virgin and Child in a Landscape",
                  "type": "Painting",
                  "share_license_status": "CC0",
                  "url": "https://clevelandart.org/art/1972.47",
                  "creators": [{"description": "Jan Gossaert (Flemish)"}],
                  "images": {
                    "web": {"url": "https://cdn.test/1972.47_web.jpg"},
                    "print": {"url": "https://cdn.test/1972.47_print.jpg"}
                  }
                },
                {
                  "id": 999999,
                  "title": "No Image Record",
                  "type": "Painting",
                  "share_license_status": "CC0",
                  "url": "https://clevelandart.org/art/0",
                  "images": {}
                }
              ]
            }
            """;

    @Test
    void discoverPrefersPrintImageAndSkipsRecordsWithoutImage() {
        StubTransport http = new StubTransport().route(SEARCH_URL, StubTransport.json(SEARCH_JSON));
        ClevelandAdapter adapter = new ClevelandAdapter(http, BASE);

        List<Candidate> out = adapter.discover(new DiscoverRequest("landscape", 2, null));

        assertThat(out).hasSize(1);
        Candidate c = out.get(0);
        assertThat(c.externalId()).isEqualTo("147016");
        assertThat(c.ref()).isEqualTo("https://cdn.test/1972.47_print.jpg");
        assertThat(c.hints())
                .containsEntry("title", "Virgin and Child in a Landscape")
                .containsEntry("author", "Jan Gossaert (Flemish)")
                .containsEntry("licenseStatus", "CC0")
                .containsEntry("sourcePage", "https://clevelandart.org/art/1972.47");
        assertThat(adapter.sourceKey()).isEqualTo("cleveland");
    }

    @Test
    void normalizeReadsDimensionsFromBytesAndGrantsPublicDomainForCc0() {
        StubTransport http = new StubTransport().route(SEARCH_URL, StubTransport.json(SEARCH_JSON));
        ClevelandAdapter adapter = new ClevelandAdapter(http, BASE);
        Candidate c = adapter.discover(new DiscoverRequest("landscape", 2, null)).get(0);

        byte[] png = StubTransport.png(300, 400);
        http.route(c.ref(), StubTransport.image(png, "image/png"));
        FetchedAsset asset = adapter.acquire(c);

        NormalizedItem item = adapter.normalize(c, asset);

        assertThat(item.width()).isEqualTo(300);
        assertThat(item.height()).isEqualTo(400);
        assertThat(item.license()).contains("CC0");
        assertThat(item.rightsFlags().canRedistribute()).isTrue();
        assertThat(item.rightsFlags().canCommercial()).isTrue();
        assertThat(item.categoryHint()).isEqualTo("art");
        assertThat(item.externalId()).isEqualTo("147016");
    }

    @Test
    void nonCc0RecordIsNormalizedAsRestricted() {
        StubTransport http = new StubTransport();
        ClevelandAdapter adapter = new ClevelandAdapter(http, BASE);
        Candidate withCopyright = new Candidate("123", "https://cdn.test/x.jpg",
                Map.of("title", "Copyrighted", "licenseStatus", "Copyrighted"));
        FetchedAsset asset = new FetchedAsset(StubTransport.png(50, 50), "image/png", "{}");

        NormalizedItem item = adapter.normalize(withCopyright, asset);

        assertThat(item.rightsFlags().canRedistribute()).isFalse();
        assertThat(item.rightsFlags().distributable()).isFalse();
    }
}
