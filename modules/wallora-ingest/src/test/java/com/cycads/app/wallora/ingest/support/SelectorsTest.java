package com.cycads.app.wallora.ingest.support;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SelectorsTest {

    private static final String HTML = """
            <ul>
              <li class="thread"><a class="title" href="/p/1"><span>One</span></a></li>
              <li class="thread"><a class="title" href="/p/2"><span>Two</span></a></li>
            </ul>
            """;

    @Test
    void defaultsToCssAndAcceptsCssPrefix() {
        Document doc = Jsoup.parse(HTML);
        assertThat(Selectors.select(doc, "li.thread")).hasSize(2);
        assertThat(Selectors.select(doc, "css: li.thread")).hasSize(2);
        assertThat(Selectors.selectFirst(doc, "css:a.title").text()).isEqualTo("One");
    }

    @Test
    void supportsXpathOnDocument() {
        Document doc = Jsoup.parse(HTML);
        assertThat(Selectors.select(doc, "xpath://li[contains(@class,'thread')]")).hasSize(2);
    }

    @Test
    void supportsRelativeXpathOnElement() {
        Document doc = Jsoup.parse(HTML);
        Element first = Selectors.selectFirst(doc, "li.thread");
        assertThat(Selectors.selectFirst(first, "xpath:.//a[contains(@class,'title')]").attr("href"))
                .isEqualTo("/p/1");
    }

    @Test
    void blankOrMissingSelectorYieldsEmpty() {
        Document doc = Jsoup.parse(HTML);
        assertThat(Selectors.select(doc, " ")).isEmpty();
        assertThat(Selectors.selectFirst(doc, null)).isNull();
        assertThat(Selectors.select(doc, "xpath:")).isEmpty();
    }
}
