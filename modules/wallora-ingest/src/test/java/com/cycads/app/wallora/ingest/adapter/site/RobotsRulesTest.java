package com.cycads.app.wallora.ingest.adapter.site;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RobotsRulesTest {

    private static final String ROBOTS = """
            # sample
            User-agent: *
            Disallow: /private
            Allow: /private/public

            User-agent: WalloraBot
            Disallow: /slow
            """;

    @Test
    void emptyRobotsAllowsEverything() {
        assertThat(RobotsRules.allowAll().isAllowed("AnyBot", "/x")).isTrue();
        assertThat(RobotsRules.parse("").isAllowed("AnyBot", "/x")).isTrue();
    }

    @Test
    void wildcardGroupBlocksButAllowsLongerException() {
        RobotsRules rules = RobotsRules.parse(ROBOTS);
        assertThat(rules.isAllowed("OtherBot", "/private/a.jpg")).isFalse();
        assertThat(rules.isAllowed("OtherBot", "/private/public/a.jpg")).isTrue();
        assertThat(rules.isAllowed("OtherBot", "/photos/a.jpg")).isTrue();
    }

    @Test
    void specificAgentGroupOverridesWildcard() {
        RobotsRules rules = RobotsRules.parse(ROBOTS);
        // WalloraBot 命中专属组：只受 /slow 约束，不再受 * 组的 /private 约束
        assertThat(rules.isAllowed("WalloraBot/0.1", "/private/x")).isTrue();
        assertThat(rules.isAllowed("WalloraBot/0.1", "/slow/x")).isFalse();
    }

    @Test
    void emptyDisallowMeansNoRestriction() {
        RobotsRules rules = RobotsRules.parse("User-agent: *\nDisallow:\n");
        assertThat(rules.isAllowed("AnyBot", "/anything")).isTrue();
    }
}
