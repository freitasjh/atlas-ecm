package br.com.fusionlf.ecm.accesscontrol.api.domain;

import java.util.List;

public enum NodeGrantSeedManifestState {

    CAPTURED,
    REVOKED,
    RESTORED,
    COMPENSATED,
    CONFLICT,
    AMBIGUOUS,
    RETENTION;

    private List<NodeGrantSeedManifestState> allowedTargets = List.of();

    static {
        CAPTURED.allowedTargets = List.of(REVOKED);
        REVOKED.allowedTargets = List.of(RESTORED, COMPENSATED);
    }

    public List<NodeGrantSeedManifestState> allowedTargets() {
        return allowedTargets;
    }

    public boolean canTransitionTo(NodeGrantSeedManifestState target) {
        return target == this || allowedTargets.contains(target);
    }
}
