package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;

/**
 * Result of {@code PUT permissions} (C7 replace-all).
 *
 * @param grants effective grants after the replacement
 * @param warnings structured warnings, never {@code null}
 * @param replayed {@code true} when the request was an idempotent replay of an already committed
 *                 operation: no new audit row and no grant mutation were performed
 */
public record PermissionReplaceResult(List<GrantView> grants, List<PermissionWarning> warnings, boolean replayed) {

    public PermissionReplaceResult {
        grants = grants == null ? List.of() : List.copyOf(grants);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
