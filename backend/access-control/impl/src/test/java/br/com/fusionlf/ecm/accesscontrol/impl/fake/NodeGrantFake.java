package br.com.fusionlf.ecm.accesscontrol.impl.fake;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeGrant;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.UUID;

public final class NodeGrantFake {

    private NodeGrantFake() {
    }

    public static NodeGrant fake() {
        return fake(UUID.randomUUID(), PermissionLevel.READ);
    }

    public static NodeGrant fake(UUID resourceId, PermissionLevel level) {
        return NodeGrant.of(UUID.randomUUID(), ResourceType.FOLDER, resourceId,
                UUID.randomUUID(), null, false, level, UUID.randomUUID());
    }

    public static NodeGrant fakeDomain(UUID companyId, UUID resourceId, UUID subjectUserId,
                                       PermissionLevel level) {
        return NodeGrant.of(companyId, ResourceType.FOLDER, resourceId,
                subjectUserId, null, false, level, UUID.randomUUID());
    }

    public static NodeGrant fakeEveryone(UUID companyId, UUID resourceId, PermissionLevel level) {
        return NodeGrant.of(companyId, ResourceType.FOLDER, resourceId,
                null, null, true, level, UUID.randomUUID());
    }
}
