package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrantOriginTest {

    @Test
    @DisplayName("whenOriginsRead_thenOnlyClosedCatalogExists")
    void whenOriginsRead_thenOnlyClosedCatalogExists() {
        assertThat(GrantOrigin.values())
                .containsExactly(GrantOrigin.MANUAL, GrantOrigin.ROOT_SEEDER, GrantOrigin.LEGACY_SEED);
    }

    @Test
    @DisplayName("whenOriginClassified_thenOnlyProvenLegacySeedIsRemovable")
    void whenOriginClassified_thenOnlyProvenLegacySeedIsRemovable() {
        assertThat(GrantOrigin.MANUAL.isRemovableLegacySeed()).isFalse();
        assertThat(GrantOrigin.ROOT_SEEDER.isRemovableLegacySeed()).isFalse();
        assertThat(GrantOrigin.LEGACY_SEED.isRemovableLegacySeed()).isTrue();
    }
}
