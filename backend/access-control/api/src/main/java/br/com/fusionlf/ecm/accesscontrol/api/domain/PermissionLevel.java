package br.com.fusionlf.ecm.accesscontrol.api.domain;

import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;

/**
 * Cumulative permission levels (RN-01): {@code READ < WRITE < DELETE < MANAGE}.
 * The effective level is compared with {@code effective.isAtLeast(required)}.
 */
public enum PermissionLevel {

    READ(1),
    WRITE(2),
    DELETE(3),
    MANAGE(4);

    private final int value;

    PermissionLevel(int value) {
        this.value = value;
    }

    public int value() {
        return value;
    }

    public boolean isAtLeast(PermissionLevel other) {
        if (other == null) {
            return false;
        }
        return this.value >= other.value;
    }

    public static PermissionLevel fromValue(int value) {
        for (PermissionLevel level : values()) {
            if (level.value == value) {
                return level;
            }
        }
        throw new DomainException("Invalid permission level: " + value);
    }
}
