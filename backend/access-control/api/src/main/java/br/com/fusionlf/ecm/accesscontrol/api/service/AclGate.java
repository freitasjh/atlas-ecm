package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeRef;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface AclGate {

    EffectivePermission load(NodeSubject subject, ResourceType type, UUID resourceId,
                            List<PathNode> ancestors);

    /**
     * Same evaluation as {@link #load}, except the target's own inheritance flag is read
     * <b>including</b> a soft-deleted row (ADENDO-03 §3.1(1)).
     *
     * <p>Guards, chain assembly, fold and the {@code 503} map are identical to {@link #load}; the
     * only difference is the reader used for the target flag. Its caller list is closed in
     * {@code DocumentLookupResolver} — no other point may call it. There is no {@code require}
     * variant: the lookup never wants {@code 403}.</p>
     */
    EffectivePermission loadIncludingDeletedTarget(NodeSubject subject, ResourceType type,
                                                   UUID resourceId, List<PathNode> ancestors);

    void require(NodeSubject subject, ResourceType type, UUID resourceId,
                 List<PathNode> ancestors, PermissionLevel minimum);

    Map<UUID, EffectivePermission> resolvePage(NodeSubject subject, ResourceType type,
                                               List<NodeRef> nodes,
                                               Map<UUID, List<PathNode>> ancestorsByNode);

    Map<UUID, EffectivePermission> filter(NodeSubject subject, ResourceType type,
                                          List<NodeRef> nodes,
                                          Map<UUID, List<PathNode>> ancestorsByNode);
}
