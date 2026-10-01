package br.com.fusionlf.ecm.document.impl.acl;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootNodeAwareness;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.api.domain.FolderCode;
import br.com.fusionlf.ecm.document.impl.entity.FolderEntity;
import br.com.fusionlf.ecm.document.impl.repository.FolderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The document side of ADR-023's inverted {@link RootNodeAwareness} port.
 *
 * <p>It is the single class that answers "is this the tenant root?" for {@code access-control}, and
 * the only reason this class adds no new production root literal is that it reads the shared
 * {@link FolderCode#ROOT} through the existing tenant-scoped lookup instead of repeating a
 * predicate. A sibling of {@link DocumentNodeInheritanceReader}, and the same placement:
 * {@code document/impl}, {@code @Service}, no wiring, no new bean in any POM.</p>
 */
@Service
public class DocumentRootNodeAwareness implements RootNodeAwareness {

    private static final Logger log = LoggerFactory.getLogger(DocumentRootNodeAwareness.class);

    private final FolderRepository folderRepository;

    public DocumentRootNodeAwareness(FolderRepository folderRepository) {
        this.folderRepository = Objects.requireNonNull(folderRepository, "folderRepository must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean isTenantRoot(UUID companyId, ResourceType type, UUID resourceId) {
        if (companyId == null || type == null || resourceId == null) {
            throw unavailable(null);
        }
        // The root is a folder by schema (`chk_root_parent` gives a ROOT row `parent_id IS NULL`),
        // so a DOCUMENT can never be one. Answering without a query also removes the class of bug
        // this port exists next to: looking a document id up in the folder table.
        if (type != ResourceType.FOLDER) {
            return false;
        }
        try {
            Optional<FolderEntity> folder = folderRepository.findByIdAndCompany(resourceId, companyId);
            return folder.map(entity -> entity.getCode() == FolderCode.ROOT).orElse(false);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            log.error("Tenant root coordinate unavailable companyId={} resourceId={}", companyId, resourceId);
            throw unavailable(e);
        }
    }

    private BaseException unavailable(Throwable cause) {
        if (cause == null) {
            return new BaseException("Tenant root coordinate is unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return new BaseException("Tenant root coordinate is unavailable", cause, HttpStatus.SERVICE_UNAVAILABLE);
    }
}
