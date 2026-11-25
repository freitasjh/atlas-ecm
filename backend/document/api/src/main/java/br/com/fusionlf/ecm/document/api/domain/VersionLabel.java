package br.com.fusionlf.ecm.document.api.domain;

import java.util.List;
import java.util.Objects;

/**
 * Pure derivation of the MAJOR.MINOR label from the ordered history of version kinds (C-06/D-03).
 *
 * <p>The first version is always {@code 1.0}, even when its recorded kind is {@code MAJOR}. For
 * every later entry, {@code MINOR} increments the minor component and {@code MAJOR} increments the
 * major component and resets the minor to zero. Nothing is persisted: the returned value is the
 * label of the <em>last</em> version in the supplied history.</p>
 */
public final class VersionLabel {

    private VersionLabel() {
    }

    public static String of(List<VersionKind> kindsInVersionOrder) {
        if (kindsInVersionOrder == null || kindsInVersionOrder.isEmpty()) {
            throw new IllegalArgumentException("kindsInVersionOrder must not be null or empty");
        }
        int major = 1;
        int minor = 0;
        for (int i = 1; i < kindsInVersionOrder.size(); i++) {
            VersionKind kind = kindsInVersionOrder.get(i);
            if (Objects.requireNonNullElse(kind, VersionKind.MINOR) == VersionKind.MAJOR) {
                major++;
                minor = 0;
            } else {
                minor++;
            }
        }
        return major + "." + minor;
    }
}
