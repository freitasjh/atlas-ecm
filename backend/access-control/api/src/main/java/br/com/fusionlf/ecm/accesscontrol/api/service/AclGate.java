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

    void require(NodeSubject subject, ResourceType type, UUID resourceId,
                 List<PathNode> ancestors, PermissionLevel minimum);

    Map<UUID, EffectivePermission> resolvePage(NodeSubject subject, ResourceType type,
                                               List<NodeRef> nodes,
                                               Map<UUID, List<PathNode>> ancestorsByNode);

    Map<UUID, EffectivePermission> filter(NodeSubject subject, ResourceType type,
                                          List<NodeRef> nodes,
                                          Map<UUID, List<PathNode>> ancestorsByNode);
}
