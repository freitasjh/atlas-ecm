package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Canonical ADR-018 capability payload of a single grant:
 * {@code permissions:["READ","WRITE","DELETE","MANAGE"]}.
 *
 * <p>The array may express any non-empty cumulative subset. The persisted level is
 * <em>derived</em> from the highest capability and implies every lower one, so
 * {@code ["READ","WRITE"]} is exactly {@code level=WRITE} in the stored state. There is no
 * persisted state "upper level without READ".</p>
 *
 * <p>Instances are immutable and ordered by level, which keeps the canonical fingerprint stable.</p>
 */
public final class AclCapabilities {

    private static final AclCapabilities NONE = new AclCapabilities(EnumSet.noneOf(PermissionLevel.class));

    private final Set<PermissionLevel> permissions;

    private AclCapabilities(Set<PermissionLevel> permissions) {
        this.permissions = permissions;
    }

    public static AclCapabilities of(Collection<PermissionLevel> permissions) {
        if (permissions == null || permissions.isEmpty()) {
            return NONE;
        }
        EnumSet<PermissionLevel> copy = EnumSet.noneOf(PermissionLevel.class);
        for (PermissionLevel permission : permissions) {
            if (permission == null) {
                return NONE;
            }
            copy.add(permission);
        }
        return copy.isEmpty() ? NONE : new AclCapabilities(copy);
    }

    /**
     * Cumulative expansion of a single level: {@code READ} for {@code READ}, {@code READ+WRITE}
     * for {@code WRITE} and so on. Used by the transitional legacy adapter only; the canonical
     * payload is always expressed with {@link #of(Collection)}.
     */
    public static AclCapabilities upTo(PermissionLevel level) {
        if (level == null) {
            return NONE;
        }
        EnumSet<PermissionLevel> cumulative = EnumSet.noneOf(PermissionLevel.class);
        for (PermissionLevel candidate : PermissionLevel.values()) {
            if (candidate.value() <= level.value()) {
                cumulative.add(candidate);
            }
        }
        return new AclCapabilities(cumulative);
    }

    public static AclCapabilities none() {
        return NONE;
    }

    public Set<PermissionLevel> permissions() {
        return Collections.unmodifiableSet(permissions);
    }

    public boolean isEmpty() {
        return permissions.isEmpty();
    }

    /** Derived persisted level: the highest capability, or {@code null} when empty. */
    public PermissionLevel level() {
        PermissionLevel highest = null;
        for (PermissionLevel permission : permissions) {
            if (highest == null || permission.value() > highest.value()) {
                highest = permission;
            }
        }
        return highest;
    }

    /**
     * Cumulative means every level from {@code READ} up to the highest declared capability is
     * present. {@code ["WRITE"]} and {@code ["READ","DELETE"]} are not cumulative (ADR-018 C1).
     */
    public boolean isCumulative() {
        PermissionLevel highest = level();
        if (highest == null) {
            return true;
        }
        for (PermissionLevel candidate : PermissionLevel.values()) {
            if (candidate.value() <= highest.value() && !permissions.contains(candidate)) {
                return false;
            }
        }
        return true;
    }

    public List<String> names() {
        return permissions.stream().map(Enum::name).toList();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AclCapabilities capabilities && permissions.equals(capabilities.permissions);
    }

    @Override
    public int hashCode() {
        return permissions.hashCode();
    }

    @Override
    public String toString() {
        return "AclCapabilities" + names();
    }
}
