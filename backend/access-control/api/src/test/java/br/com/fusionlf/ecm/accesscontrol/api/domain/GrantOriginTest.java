package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GrantOriginTest {

    @Test
    @DisplayName("whenOriginsRead_thenOnlyClosedCatalogExists")
    void whenOriginsRead_thenOnlyClosedCatalogExists() {
        assertThat(GrantOrigin.values())
                .containsExactly(GrantOrigin.MANUAL, GrantOrigin.ROOT_SEEDER, GrantOrigin.LEGACY_SEED,
                        GrantOrigin.ROOT_BASELINE);
    }

    @Test
    @DisplayName("whenOriginClassified_thenOnlyProvenLegacySeedIsRemovable")
    void whenOriginClassified_thenOnlyProvenLegacySeedIsRemovable() {
        assertThat(GrantOrigin.MANUAL.isRemovableLegacySeed()).isFalse();
        assertThat(GrantOrigin.ROOT_SEEDER.isRemovableLegacySeed()).isFalse();
        assertThat(GrantOrigin.LEGACY_SEED.isRemovableLegacySeed()).isTrue();
        assertThat(GrantOrigin.ROOT_BASELINE.isRemovableLegacySeed()).isFalse();
    }

    @Test
    @DisplayName("whenOriginIsSystemOwned_thenOnlyTheRootBaselineIsSystemOwned")
    void whenOriginIsSystemOwned_thenOnlyTheRootBaselineIsSystemOwned() {
        assertThat(GrantOrigin.ROOT_BASELINE.isSystemOwned()).isTrue();
        assertThat(GrantOrigin.MANUAL.isSystemOwned()).isFalse();
        assertThat(GrantOrigin.ROOT_SEEDER.isSystemOwned()).isFalse();
        assertThat(GrantOrigin.LEGACY_SEED.isSystemOwned()).isFalse();
    }
}
