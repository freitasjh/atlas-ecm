package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.PersonalNodeAwareness;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The document side of ADR-022 rev.3's inverted {@link PersonalNodeAwareness} port (BE-07).
 *
 * <p>It answers "is this node inside a personal area, and who owns it?" by walking the materialised
 * folder path — never by reading a flag on the node itself. A personal folder carries
 * {@code owner_company_user_id}; its descendants do not, so the walk-up is what makes the veto cover
 * subfolders and documents (SPEC §12.1). A document is resolved through its parent folder.</p>
 *
 * <p>A sibling of {@link DocumentRootNodeAwareness}: {@code document/impl}, {@code @Service}, no
 * wiring, no new bean in any POM. The port is declared in {@code access-control/api} and implemented
 * here so the dependency runs inward-out and {@code access-control/impl} never imports
 * {@code document}.</p>
 *
 * <p><b>Fail-closed.</b> An incomplete scope or a broken read answers {@code 503}, never an empty
 * area: "I don't know" must not become "it is not personal", or the write guards that ask this port
 * would disarm silently. An <em>absent</em> node, however, is a legitimate empty answer — the
 * caller's own anti-oracle already owns the {@code 404}.</p>
 */
@Service
public class DocumentPersonalNodeAwareness implements PersonalNodeAwareness {

    private static final Logger log = LoggerFactory.getLogger(DocumentPersonalNodeAwareness.class);

    private final FolderRepository folderRepository;
    private final DocumentRepository documentRepository;

    public DocumentPersonalNodeAwareness(FolderRepository folderRepository,
                                         DocumentRepository documentRepository) {
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isWithinPersonalArea(UUID companyId, ResourceType type, UUID resourceId) {
        return ownerOf(companyId, type, resourceId).isPresent();
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<UUID> ownerOf(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            throw unavailable(null);
        }
        try {
            List<UUID> chain = folderChainNearestFirst(companyId, type, resourceId);
            if (chain.isEmpty()) {
                return Optional.empty();
            }
            Map<UUID, FolderEntity> byId = new LinkedHashMap<>();
            for (FolderEntity entity : folderRepository.findByIds(companyId, chain)) {
                byId.put(entity.getId(), entity);
            }
            for (UUID folderId : chain) {
                FolderEntity folder = byId.get(folderId);
                if (folder == null) {
                    // A missing ancestor of a materialised path is an inconsistent snapshot, not a
                    // corporate folder: fail closed rather than treat the chain as ownerless.
                    throw unavailable(null);
                }
                if (folder.getOwnerCompanyUserId() != null) {
                    return Optional.of(folder.getOwnerCompanyUserId());
                }
            }
            return Optional.empty();
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Personal area coordinate unavailable companyId={} type={} resourceId={}",
                    companyId, type, resourceId);
            throw unavailable(e);
        }
    }

    /**
     * Folder ids on the materialised path of the node, <b>nearest first</b> (self/parent, then
     * ancestors up to the root). A document contributes its parent folder as the head of the chain.
     * An absent node (or a document without a parent) answers an empty chain — a legitimate "not
     * personal", not an error.
     */
    private List<UUID> folderChainNearestFirst(UUID companyId, ResourceType type, UUID resourceId) {
        String path;
        UUID selfId;
        if (type == ResourceType.DOCUMENT) {
            DocumentEntity document = documentRepository.findActiveByIdAndCompany(resourceId, companyId)
                    .orElse(null);
            if (document == null || document.getParentFolderId() == null) {
                return List.of();
            }
            FolderEntity parent = folderRepository.findByIdAndCompany(document.getParentFolderId(), companyId)
                    .orElse(null);
            if (parent == null) {
                throw unavailable(null);
            }
            path = parent.getPath();
            selfId = parent.getId();
        } else {
            FolderEntity folder = folderRepository.findByIdAndCompany(resourceId, companyId).orElse(null);
            if (folder == null) {
                return List.of();
            }
            path = folder.getPath();
            selfId = folder.getId();
        }
        return parseNearestFirst(path, selfId);
    }

    private List<UUID> parseNearestFirst(String path, UUID selfId) {
        if (path == null) {
            throw unavailable(null);
        }
        List<UUID> pathOrder = new ArrayList<>();
        for (String part : path.split("/")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                pathOrder.add(UUID.fromString(part));
            } catch (IllegalArgumentException e) {
                log.error("Personal area snapshot is invalid");
                throw unavailable(e);
            }
        }
        if (!pathOrder.contains(selfId)) {
            pathOrder.add(selfId);
        }
        List<UUID> nearestFirst = new ArrayList<>(pathOrder.size());
        for (int i = pathOrder.size() - 1; i >= 0; i--) {
            nearestFirst.add(pathOrder.get(i));
        }
        return nearestFirst;
    }

    private BaseException unavailable(Throwable cause) {
        if (cause == null) {
            return new BaseException("Personal area coordinate is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return new BaseException("Personal area coordinate is unavailable", cause, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
