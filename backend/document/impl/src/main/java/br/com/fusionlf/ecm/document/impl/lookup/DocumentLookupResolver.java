package br.com.fusionlf.ecm.document.impl.lookup;

import br.com.fusionlf.ecm.accesscontrol.api.domain.EffectivePermission;
import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PathNode;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.service.AclGate;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.document.impl.acl.AclContextAssembler;
import br.com.fusionlf.ecm.document.impl.entity.DocumentEntity;
import br.com.fusionlf.ecm.document.impl.repository.DocumentRepository;
import br.com.fusionlf.ecm.metadata.api.exception.MetadataLookupUnavailableException;
import br.com.fusionlf.ecm.metadata.api.port.MetadataLookupResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Implementation of the frozen port {@code MetadataLookupResolver} (SPEC §3.4, ADENDO-03).
 *
 * <p>Steps, in the binding order:</p>
 * <ol>
 *   <li>target read <b>without</b> the {@code deleted_at} filter, tenant-scoped
 *       ({@code findByIdAndCompanyIncludingDeleted}) — a soft-deleted target stays referencable;</li>
 *   <li>document type compared in Java, so "wrong type" and "does not exist" walk the same
 *       path;</li>
 *   <li>ACL chain of the <b>parent folder</b>, materialised by
 *       {@code documentChainIncludingDeleted} (parent node prepended);</li>
 *   <li>{@code loadIncludingDeletedTarget} with the subject resolved once per request through
 *       {@link AclSubjectRequestCache}, and level {@code >= READ}.</li>
 * </ol>
 *
 * <p>Four causes collapse into {@code false} — absent, another tenant, wrong type, no READ — and
 * every server-side doubt collapses into the neutral {@code 503}
 * ({@link MetadataLookupUnavailableException}). {@code AclGate.load} is never used here: it
 * re-reads the target with the {@code deleted_at} filter and would turn every deleted target back
 * into a {@code 406} (the {@code N1} defect). {@code AclGate.require} is never used either: the
 * lookup has no {@code 403}.</p>
 */
@Service
public class DocumentLookupResolver implements MetadataLookupResolver {

    private static final Logger log = LoggerFactory.getLogger(DocumentLookupResolver.class);

    private final DocumentRepository documentRepository;
    private final AclContextAssembler aclContextAssembler;
    private final AclGate aclGate;
    private final AclSubjectRequestCache subjectCache;
    private final boolean enforcementEnabled;

    public DocumentLookupResolver(DocumentRepository documentRepository,
                                  AclContextAssembler aclContextAssembler,
                                  AclGate aclGate,
                                  AclSubjectRequestCache subjectCache,
                                  @Value("${atlas.acl.enforcement.enabled:true}") boolean enforcementEnabled) {
        this.documentRepository = Objects.requireNonNull(documentRepository,
                "documentRepository must not be null");
        // Nullable on purpose: O1 of SPEC §3.4.1 treats an absent ACL collaborator as "cannot
        // decide" and answers 503 — the same predicate DocumentServiceImpl applies today. Failing
        // fast here would move that decision to bean creation and lose the neutral status.
        this.aclContextAssembler = aclContextAssembler;
        this.aclGate = aclGate;
        this.subjectCache = Objects.requireNonNull(subjectCache, "subjectCache must not be null");
        this.enforcementEnabled = enforcementEnabled;
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public boolean canReference(UUID targetDocumentId, UUID lookupTypeId, UUID companyId) {
        String cacheKey = cacheKey(targetDocumentId, lookupTypeId, companyId);
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (cacheKey != null && attributes != null) {
            Object cached = attributes.getAttribute(cacheKey, RequestAttributes.SCOPE_REQUEST);
            if (cached instanceof Boolean cachedResult) {
                return cachedResult;
            }
        }
        try {
            requireAclAvailable();
            if (targetDocumentId == null || lookupTypeId == null || companyId == null) {
                return false;
            }
            DocumentEntity target = documentRepository
                    .findByIdAndCompanyIncludingDeleted(targetDocumentId, companyId)
                    .orElse(null);
            if (target == null) {
                if (cacheKey != null && attributes != null) {
                    attributes.setAttribute(cacheKey, Boolean.FALSE, RequestAttributes.SCOPE_REQUEST);
                }
                return false;
            }
            if (!lookupTypeId.equals(target.getDocumentTypeId())) {
                if (cacheKey != null && attributes != null) {
                    attributes.setAttribute(cacheKey, Boolean.FALSE, RequestAttributes.SCOPE_REQUEST);
                }
                return false;
            }
            List<PathNode> chain = aclContextAssembler
                    .documentChainIncludingDeleted(targetDocumentId, companyId);
            if (chain == null || chain.stream().anyMatch(Objects::isNull)) {
                throw new MetadataLookupUnavailableException();
            }
            NodeSubject subject = subjectCache.resolve(companyId, aclContextAssembler::currentSubject);
            EffectivePermission permission = aclGate.loadIncludingDeletedTarget(subject,
                    ResourceType.DOCUMENT, targetDocumentId, List.copyOf(chain));
            boolean result = permission != null && permission.level() != null
                    && permission.level().isAtLeast(PermissionLevel.READ);
            if (cacheKey != null && attributes != null) {
                attributes.setAttribute(cacheKey, Boolean.valueOf(result), RequestAttributes.SCOPE_REQUEST);
            }
            return result;
        } catch (BaseException e) {
            if (e.getHttpStatus() == HttpStatus.SERVICE_UNAVAILABLE) {
                throw new MetadataLookupUnavailableException();
            }
            // 404 here means the server's snapshot is incomplete, never "the client target does not
            // exist" (that was decided in step 1). Rethrowing it would institutionalise the oracle
            // forbidden by INV-F4, so it becomes deny. No submitted value in the log.
            log.warn("Metadata lookup denied on inconsistent server state");
            if (cacheKey != null && attributes != null) {
                attributes.setAttribute(cacheKey, Boolean.FALSE, RequestAttributes.SCOPE_REQUEST);
            }
            return false;
        } catch (RuntimeException e) {
            log.error("Metadata lookup dependency unavailable");
            throw new MetadataLookupUnavailableException();
        }
    }

    /**
     * O1 of SPEC §3.4.1: with enforcement off, or with the ACL collaborators absent, nothing can be
     * decided — and "cannot decide" is a neutral {@code 503}, never a permissive answer.
     *
     * <p>Note that this guard is <b>inside</b> the same {@code try} as the step-1 read (O0): the
     * read is server work too, and an infrastructure failure there must surface as {@code 503}
     * instead of falling through to the global {@code 500} catch-all.</p>
     */
    private String cacheKey(UUID targetDocumentId, UUID lookupTypeId, UUID companyId) {
        if (targetDocumentId == null || lookupTypeId == null || companyId == null) {
            return null;
        }
        return "atlas.lookup.canReference:" + targetDocumentId + ":" + lookupTypeId + ":" + companyId;
    }

    private void requireAclAvailable() {
        if (!enforcementEnabled || aclGate == null || aclContextAssembler == null) {
            throw new MetadataLookupUnavailableException();
        }
    }
}
