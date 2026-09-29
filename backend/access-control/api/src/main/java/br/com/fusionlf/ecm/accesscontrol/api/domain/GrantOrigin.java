package br.com.fusionlf.ecm.accesscontrol.api.domain;

public enum GrantOrigin {

    MANUAL,
    ROOT_SEEDER,
    LEGACY_SEED;

    public boolean isRemovableLegacySeed() {
        return this == LEGACY_SEED;
    }
}
