package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.NodeInheritanceReader;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import br.com.fusionlf.atlas.ecm.impl.exception.TenantResourceNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Document-backed {@link NodeInheritanceReader} (F4 BE-30a).
 *
 * <p>Reads the real {@code inherit_permissions} flag and the real ancestor chain
 * from {@code folders.path}. Replaces the F3 placeholder that assumed
 * {@code inherit=true} with an empty chain. Lives in {@code document/impl} so the
 * {@code access-control} boundary (no dependency on {@code document}) holds.</p>
 */
@Service
public class DocumentNodeInheritanceReader implements NodeInheritanceReader {

    private static final Logger log = LoggerFactory.getLogger(DocumentNodeInheritanceReader.class);

    private final FolderRepository folderRepository;
    private final DocumentRepository documentRepository;
    private final AclContextAssembler assembler;

    public DocumentNodeInheritanceReader(FolderRepository folderRepository,
                                         DocumentRepository documentRepository,
                                         AclContextAssembler assembler) {
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
        this.documentRepository = Objects.requireNonNull(documentRepository, "documentRepository must not be null");
        this.assembler = Objects.requireNonNull(assembler, "assembler must not be null");
    }

    @Override
    public boolean inheritPermissions(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            throw unavailable("ACL inheritance snapshot is incomplete");
        }
        if (type == ResourceType.DOCUMENT) {
            return assembler.documentInherit(resourceId, companyId);
        }
        return assembler.folderInherit(resourceId, companyId);
    }

    /**
     * Inclusive-deleted variant (ADENDO-03 §3.1(4)): only {@code DOCUMENT} changes — it reads the
     * row <b>including</b> the soft-deleted one, so a deleted target is still evaluable. Every other
     * type delegates to {@link #inheritPermissions}, so folders keep byte-for-byte behaviour (there
     * is no folder soft-delete). An absent row in the tenant stays a generic {@code 404}.
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean inheritPermissionsIncludingDeleted(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            throw unavailable("ACL inheritance snapshot is incomplete");
        }
        if (type == ResourceType.DOCUMENT) {
            return documentRepository.findByIdAndCompanyIncludingDeleted(resourceId, companyId)
                    .map(DocumentEntity::isInheritPermissions)
                    .orElseThrow(() -> new TenantResourceNotFoundException("Resource not found"));
        }
        return inheritPermissions(companyId, type, resourceId);
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<UUID> ancestorIds(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            return List.of();
        }
        if (type == ResourceType.DOCUMENT) {
            return assembler.documentChain(resourceId, companyId).stream()
                    .map(node -> node.id())
                    .toList();
        }
        return assembler.folderChain(resourceId, companyId).stream()
                .map(node -> node.id())
                .toList();
    }

    /**
     * Batch inheritance flags. A resource that does not exist is <b>omitted</b> instead of being
     * defaulted to {@code true}: the caller ({@code AclChainBuilder}) then answers 503 for the
     * incomplete snapshot, so a phantom UUID can never inherit permissions permissively.
     */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Map<UUID, Boolean> inheritPermissionsBatch(UUID companyId, ResourceType type,
                                                      Collection<UUID> resourceIds) {
        Map<UUID, Boolean> flags = new LinkedHashMap<>();
        if (companyId == null || type == null || resourceIds == null || resourceIds.isEmpty()) {
            return flags;
        }
        if (type == ResourceType.DOCUMENT) {
            documentRepository.findByIds(companyId, resourceIds)
                    .forEach(entity -> flags.put(entity.getId(), entity.isInheritPermissions()));
        } else {
            folderRepository.findByIds(companyId, resourceIds)
                    .forEach(entity -> flags.put(entity.getId(), entity.isInheritPermissions()));
        }
        return flags;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void setInheritPermissions(UUID companyId, ResourceType type, UUID resourceId, boolean inherit) {
        if (companyId == null || type == null || resourceId == null) {
            return;
        }
        if (type == ResourceType.DOCUMENT) {
            documentRepository.findActiveByIdAndCompany(resourceId, companyId).ifPresent(entity -> {
                entity.setInheritPermissions(inherit);
                documentRepository.update(entity);
            });
            return;
        }
        folderRepository.findByIdAndCompany(resourceId, companyId).ifPresent(entity -> {
            entity.setInheritPermissions(inherit);
            folderRepository.update(entity);
        });
        log.info("acl_action=SET_INHERITANCE_PERSISTED companyId={} resourceType={} resourceId={} inherit={}",
                companyId, type, resourceId, inherit);
    }

    private BaseException unavailable(String message) {
        return new BaseException(message, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
