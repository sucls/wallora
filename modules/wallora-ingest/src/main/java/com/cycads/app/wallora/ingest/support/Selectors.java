package com.cycads.app.wallora.ingest.support;

import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

/**
 * HTML 选择器统一入口：默认 CSS，可用 {@code xpath:} 前缀切换为 XPath（jsoup 1.24 内置
 * {@link Element#selectXpath(String)}），{@code css:} 前缀等价于默认。
 *
 * <p>位于 {@code support} 层，供站点适配器与预设配置共用；所有站点选择器字段都经此解析。
 */
public final class Selectors {

    private Selectors() {
    }

    public static Elements select(Element root, String selector) {
        if (root == null || selector == null || selector.isBlank()) {
            return new Elements();
        }
        String s = selector.trim();
        if (s.regionMatches(true, 0, "xpath:", 0, 6)) {
            String xpath = s.substring(6).trim();
            return xpath.isEmpty() ? new Elements() : root.selectXpath(xpath);
        }
        if (s.regionMatches(true, 0, "css:", 0, 4)) {
            String css = s.substring(4).trim();
            return css.isEmpty() ? new Elements() : root.select(css);
        }
        return root.select(s);
    }

    public static Element selectFirst(Element root, String selector) {
        Elements elements = select(root, selector);
        return elements.isEmpty() ? null : elements.first();
    }
}
