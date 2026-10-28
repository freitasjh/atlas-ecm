package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import br.com.fusionlf.ecm.organization.api.service.GroupMembershipQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Assembles the ACL evaluation context once per request (F4 BE-30a, SPEC §4.7/C14).
 *
 * <p>{@link NodeSubject} (company + user + ACTIVE groups) is resolved exactly once;
 * ancestor chains come from the real {@code folders.path} with the real
 * {@code inherit_permissions} flag from the database — never a placeholder.
 * Ordering is nearest-first with the root last.</p>
 */
@Component
public class AclContextAssembler {

    private static final Logger log = LoggerFactory.getLogger(AclContextAssembler.class);

    private final FolderRepository folderRepository;
    private final DocumentRepository documentRepository;
    private final GroupMembershipQuery membershipQuery;

    public AclContextAssembler(FolderRepository folderRepository,
                               DocumentRepository documentRepository,
                               GroupMembershipQuery membershipQuery) {
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository must not be null");
        this.membershipQuery = Objects.requireNonNull(membershipQuery, "membershipQuery must not be null");
    }

    public NodeSubject currentSubject() {
        UUID companyId = CompanyContext.getCurrentCompanyId();
        UUID companyUserId = CompanyContext.getCurrentCompanyUserId();
        if (companyId == null || companyUserId == null) {
            throw new TenantResourceNotFoundException("Resource not found");
        }
        try {
            List<UUID> groups = membershipQuery.findActiveGroupIds(companyUserId);
            if (groups == null) {
                throw unavailable("ACL group membership snapshot is unavailable");
            }
            return new NodeSubject(companyId, companyUserId, groups);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("ACL group membership dependency unavailable");
            throw unavailable("ACL group membership snapshot is unavailable");
        }
    }

    public List<PathNode> folderChain(UUID folderId, UUID companyId) {
        FolderEntity self = folderRepository.findByIdAndCompany(folderId, companyId)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
        return chainFromPath(self.getPath(), folderId, companyId);
    }

    public List<PathNode> documentChain(UUID documentId, UUID companyId) {
        DocumentEntity self = documentRepository.findActiveByIdAndCompany(documentId, companyId)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
        if (self.getParentFolderId() == null) {
            throw unavailable("Document inheritance snapshot is unavailable");
        }
        FolderEntity parent = folderRepository.findByIdAndCompany(self.getParentFolderId(), companyId)
                .orElseThrow(() -> unavailable("Document inheritance snapshot is unavailable"));
        List<PathNode> chain = new ArrayList<>();
        chain.add(new PathNode(parent.getId(), parent.getDepth(), parent.isInheritPermissions()));
        chain.addAll(chainFromPath(parent.getPath(), parent.getId(), companyId));
        return chain;
    }

    /**
     * Chain of a lookup target whose row may be <b>soft-deleted</b> (ADENDO-03 §3.1(3)).
     *
     * <p>Identical to {@link #documentChain} except for the target read: the row is read
     * <b>including</b> the deleted one. The parent node is prepended explicitly because
     * {@code chainFromPath} removes the node itself, so the parent's node-local grants would
     * otherwise never be folded — the first element would be the grand-parent.</p>
     */
    public List<PathNode> documentChainIncludingDeleted(UUID documentId, UUID companyId) {
        DocumentEntity self = documentRepository.findByIdAndCompanyIncludingDeleted(documentId, companyId)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
        if (self.getParentFolderId() == null) {
            throw unavailable("Document inheritance snapshot is unavailable");
        }
        FolderEntity parent = folderRepository.findByIdAndCompany(self.getParentFolderId(), companyId)
                .orElseThrow(() -> unavailable("Document inheritance snapshot is unavailable"));
        List<PathNode> chain = new ArrayList<>();
        chain.add(new PathNode(parent.getId(), parent.getDepth(), parent.isInheritPermissions()));
        chain.addAll(chainFromPath(parent.getPath(), parent.getId(), companyId));
        return chain;
    }

    public boolean folderInherit(UUID folderId, UUID companyId) {
        return folderRepository.findByIdAndCompany(folderId, companyId)
                .map(FolderEntity::isInheritPermissions)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
    }

    public boolean documentInherit(UUID documentId, UUID companyId) {
        return documentRepository.findActiveByIdAndCompany(documentId, companyId)
                .map(DocumentEntity::isInheritPermissions)
                .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
    }

    public Map<UUID, List<PathNode>> folderChainsFor(UUID companyId, List<UUID> folderIds) {
        if (folderIds == null || folderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, FolderEntity> byId = new LinkedHashMap<>();
        for (FolderEntity entity : folderRepository.findByIds(companyId, folderIds)) {
            byId.put(entity.getId(), entity);
        }
        Map<UUID, List<PathNode>> result = new LinkedHashMap<>();
        for (UUID id : folderIds) {
            FolderEntity self = byId.get(id);
            if (self == null) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            result.put(id, chainFromEntities(self.getPath(), id, byId, companyId));
        }
        return result;
    }

    public Map<UUID, List<PathNode>> folderChainsForEntities(UUID companyId, List<FolderEntity> entities) {
        if (entities == null || entities.isEmpty()) {
            return Map.of();
        }
        Map<UUID, FolderEntity> byId = new LinkedHashMap<>();
        List<UUID> ids = new ArrayList<>(entities.size());
        for (FolderEntity entity : entities) {
            if (entity != null && entity.getId() != null) {
                byId.put(entity.getId(), entity);
                ids.add(entity.getId());
            }
        }
        Map<UUID, List<PathNode>> result = new LinkedHashMap<>();
        for (UUID id : ids) {
            result.put(id, chainFromEntities(byId.get(id).getPath(), id, byId, companyId));
        }
        return result;
    }

    public Map<UUID, List<PathNode>> documentAncestorsFor(UUID companyId,
                                                          Map<UUID, UUID> parentByDocument) {
        if (parentByDocument == null || parentByDocument.isEmpty()) {
            return Map.of();
        }
        List<UUID> parentIds = parentByDocument.values().stream()
                .filter(Objects::nonNull).distinct().toList();
        Map<UUID, FolderEntity> parentsById = new LinkedHashMap<>();
        for (FolderEntity entity : folderRepository.findByIds(companyId, parentIds)) {
            parentsById.put(entity.getId(), entity);
        }
        for (FolderEntity entity : parentsById.values().stream().toList()) {
            chainFromEntities(entity.getPath(), entity.getId(), parentsById, companyId);
        }
        Map<UUID, List<PathNode>> result = new LinkedHashMap<>();
        for (Map.Entry<UUID, UUID> entry : parentByDocument.entrySet()) {
            FolderEntity parent = parentsById.get(entry.getValue());
            if (parent == null) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            List<PathNode> chain = new ArrayList<>();
            chain.add(new PathNode(parent.getId(), parent.getDepth(), parent.isInheritPermissions()));
            chain.addAll(chainFromEntities(parent.getPath(), parent.getId(), parentsById, companyId));
            result.put(entry.getKey(), chain);
        }
        return result;
    }

    private List<PathNode> chainFromPath(String path, UUID selfId, UUID companyId) {
        List<UUID> ancestorIds = parseAncestorIds(path, selfId);
        if (ancestorIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, FolderEntity> byId = new LinkedHashMap<>();
        for (FolderEntity entity : folderRepository.findByIds(companyId, ancestorIds)) {
            byId.put(entity.getId(), entity);
        }
        List<PathNode> chain = new ArrayList<>(ancestorIds.size());
        for (UUID id : ancestorIds) {
            FolderEntity entity = byId.get(id);
            if (entity == null) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            chain.add(new PathNode(id, entity.getDepth(), entity.isInheritPermissions()));
        }
        return chain;
    }

    private List<PathNode> chainFromEntities(String path, UUID selfId, Map<UUID, FolderEntity> preloaded,
                                             UUID companyId) {
        List<UUID> ancestorIds = parseAncestorIds(path, selfId);
        if (ancestorIds.isEmpty()) {
            return List.of();
        }
        List<UUID> missing = new ArrayList<>();
        for (UUID id : ancestorIds) {
            if (!preloaded.containsKey(id)) {
                missing.add(id);
            }
        }
        if (!missing.isEmpty()) {
            for (FolderEntity entity : folderRepository.findByIds(companyId, missing)) {
                preloaded.put(entity.getId(), entity);
            }
        }
        List<PathNode> chain = new ArrayList<>(ancestorIds.size());
        for (UUID id : ancestorIds) {
            FolderEntity entity = preloaded.get(id);
            if (entity == null) {
                throw unavailable("ACL inheritance snapshot is incomplete");
            }
            chain.add(new PathNode(id, entity.getDepth(), entity.isInheritPermissions()));
        }
        return chain;
    }

    private BaseException unavailable(String message) {
        return new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    private List<UUID> parseAncestorIds(String path, UUID selfId) {
        if (path == null) {
            throw unavailable("ACL inheritance snapshot is unavailable");
        }
        List<UUID> all = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                all.add(UUID.fromString(part));
            } catch (IllegalArgumentException e) {
                log.error("ACL inheritance snapshot is invalid");
                throw unavailable("ACL inheritance snapshot is invalid");
            }
        }
        all.removeIf(id -> id.equals(selfId));
        List<UUID> nearestFirst = new ArrayList<>(all.size());
        for (int i = all.size() - 1; i >= 0; i--) {
            nearestFirst.add(all.get(i));
        }
        return nearestFirst;
    }
}
