package br.com.fusionlf.ecm.accesscontrol.api.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface NodeInheritanceReader {

    boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId);

    List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId);

    void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId, boolean inherit);

    /**
     * Resource type of the <b>ancestors</b> of a node, never of the node itself.
     *
     * <p>The node tree is a folder hierarchy with documents hanging from folders, so an ancestor is
     * always a {@code FOLDER}: the ancestors of a {@code FOLDER} are folders and the ancestors of a
     * {@code DOCUMENT} are the folders of its parent chain. A caller walking a chain must read the
     * inheritance flag of each ancestor with this type - asking with the type of the target makes
     * the reader resolve a folder id against the document table, which fails closed with a
     * {@code 404} and denies every document write (B6.2 fix).</p>
     *
     * <p>Returns {@code null} for an unknown target so the chain builder answers an invalid
     * snapshot ({@code 503}) instead of guessing a type.</p>
     */
    default ResourceType ancestorType(ResourceType targetType) {
        return targetType == null ? null : ResourceType.FOLDER;
    }

    default Map<UUID, Boolean> inheritPermissionsBatch(UUID companyId, ResourceType type,
                                                       Collection<UUID> resourceIds) {
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        if (resourceIds == null) {
            return flags;
        }
        for (UUID id : resourceIds) {
            if (id != null) {
                flags.put(id, inheritPermissions(companyId, type, id));
            }
        }
        return flags;
    }
}
