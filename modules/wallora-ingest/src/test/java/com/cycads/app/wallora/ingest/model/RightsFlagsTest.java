package com.cycads.app.wallora.ingest.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RightsFlagsTest {

    @Test
    void publicDomainAndOwnWorkAreDistributable() {
        assertThat(RightsFlags.publicDomain().distributable()).isTrue();
        assertThat(RightsFlags.ownWork().distributable()).isTrue();
    }

    @Test
    void unknownRightsAreNotDistributable() {
        RightsFlags unknown = RightsFlags.unknown();
        assertThat(unknown.distributable()).isFalse();
        assertThat(unknown.canRedistribute()).isFalse();
        assertThat(unknown.canCommercial()).isFalse();
    }

    @Test
    void restrictedForbidsRedistribution() {
        RightsFlags restricted = RightsFlags.restricted();
        assertThat(restricted.distributable()).isFalse();
        assertThat(restricted.canRedistribute()).isFalse();
        assertThat(restricted.canCommercial()).isFalse();
    }
}
