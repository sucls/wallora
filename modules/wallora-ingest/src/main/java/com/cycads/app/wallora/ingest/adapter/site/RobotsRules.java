package com.cycads.app.wallora.ingest.adapter.site;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * robots.txt 的最小子集解析：按 User-agent 分组，取最长匹配规则，等长时 Allow 优先。
 *
 * <p>刻意保持简单，只回答「这个路径能不能抓」这一个问题；不做通配符、正则、Crawl-delay。
 * 抓不到 robots.txt 时按允许处理（行业惯例），但一旦返回 Disallow 就必须遵守。
 */
public final class RobotsRules {

    private record Rule(String agent, boolean allow, String path) {
    }

    private final List<Rule> rules;

    private RobotsRules(List<Rule> rules) {
        this.rules = rules;
    }

    public static RobotsRules allowAll() {
        return new RobotsRules(List.of());
    }

    public static RobotsRules parse(String content) {
        if (content == null || content.isBlank()) {
            return allowAll();
        }
        List<Rule> parsed = new ArrayList<>();
        List<String> currentAgents = new ArrayList<>();
        boolean seenRule = false;

        for (String raw : content.split("\\R")) {
            String line = stripComment(raw).trim();
            if (line.isEmpty()) {
                continue;
            }
            int idx = line.indexOf(':');
            if (idx <= 0) {
                continue;
            }
            String key = line.substring(0, idx).trim().toLowerCase(Locale.ROOT);
            String value = line.substring(idx + 1).trim();

            if ("user-agent".equals(key)) {
                if (seenRule) {
                    currentAgents = new ArrayList<>();
                    seenRule = false;
                }
                currentAgents.add(value.toLowerCase(Locale.ROOT));
            } else if ("allow".equals(key) || "disallow".equals(key)) {
                if (currentAgents.isEmpty()) {
                    continue;
                }
                seenRule = true;
                // 兼容 "Disallow:" 空值：表示不限制，跳过
                if (value.isEmpty()) {
                    continue;
                }
                for (String agent : currentAgents) {
                    parsed.add(new Rule(agent, "allow".equals(key), value));
                }
            }
        }
        return new RobotsRules(parsed);
    }

    private static String stripComment(String line) {
        int i = line.indexOf('#');
        return i >= 0 ? line.substring(0, i) : line;
    }

    /**
     * @param userAgent 抓取方 UA（取小写子串匹配）
     * @param path      形如 /photos/123（含查询串时可一并传入）
     */
    public boolean isAllowed(String userAgent, String path) {
        if (rules.isEmpty()) {
            return true;
        }
        String ua = userAgent == null ? "" : userAgent.toLowerCase(Locale.ROOT);
        boolean hasSpecific = rules.stream()
                .anyMatch(r -> !"*".equals(r.agent()) && ua.contains(r.agent()));

        int bestLen = -1;
        boolean bestAllow = true;
        for (Rule r : rules) {
            boolean applies = hasSpecific ? (!"*".equals(r.agent()) && ua.contains(r.agent())) : "*".equals(r.agent());
            if (!applies) {
                continue;
            }
            if (!path.startsWith(r.path())) {
                continue;
            }
            if (r.path().length() > bestLen) {
                bestLen = r.path().length();
                bestAllow = r.allow();
            } else if (r.path().length() == bestLen && r.allow()) {
                bestAllow = true; // 等长时 Allow 优先
            }
        }
        return bestLen < 0 || bestAllow;
    }
}
