package br.com.fusionlf.ecm.company.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyFilter;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.exception.CompanyImmutableFieldException;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import br.com.fusionlf.ecm.company.api.util.SlugUtils;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.impl.scope.GlobalRowScope;
import br.com.fusionlf.ecm.company.impl.entity.CompanyEntity;
import br.com.fusionlf.ecm.company.impl.mapper.CompanyDomainMapper;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import br.com.fusionlf.ecm.company.impl.repository.CompanyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class CompanyServiceImpl implements CompanyService {

    private static final Logger logger = LoggerFactory.getLogger(CompanyServiceImpl.class);

    /**
     * The single "absent or out of scope" answer of the {@code company} row (acl-global-row-scope).
     * One supplier, used by BOTH the "no such company" path and the scope refusal, so the two
     * responses cannot drift apart. The body carries no id and no slug: the caller already knows
     * which one it asked for, and echoing it is what lets a tenant compare two probes.
     */
    private static final Supplier<BaseException> COMPANY_NOT_FOUND =
            () -> new ObjectNotFoundException("Company not found", HttpStatus.NOT_FOUND);

    private final CompanyRepository repository;
    private final CompanyCreateRateLimiter rateLimiter;
    private final TenantRootProvisioner rootProvisioner;
    private final AuditRecorder auditRecorder;

    public CompanyServiceImpl(CompanyRepository repository,
                              CompanyCreateRateLimiter rateLimiter,
                              TenantRootProvisioner rootProvisioner,
                              AuditRecorder auditRecorder) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.rootProvisioner = Objects.requireNonNull(rootProvisioner, "rootProvisioner must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-007: 1 audit event per persisted company write. The draft override carries the
     * RESULT companyId only when no valid company context exists (platform/onboarding);
     * otherwise the recorder resolves the tenant from the context.
     * Batch 5.1: an internal composite flow (public registration) suppresses this nested
     * row via CompanyContext.suppressAudit() -- the outer flow owns the single honest row.
     */
    private void recordAudit(AuditAction action, UUID resourceId, UUID resultCompanyId, String details) {
        if (CompanyContext.isAuditSuppressed()) {
            return;
        }
        UUID override = CompanyContext.getCurrentCompanyId() == null ? resultCompanyId : null;
        auditRecorder.record(new AuditEventDraft(
                action, "COMPANY", resourceId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + resourceId + ":" + UUID.randomUUID(),
                action.name() + ":" + resourceId, details, override));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Company create(Company company) throws BaseException {
        try {
            String clientIp = resolveClientIp();
            String userKey = resolveUserKey(company);
            rateLimiter.checkAllowed(clientIp, userKey);

            validateWebsite(company.getWebsite());

            if (company.getDocument() == null) {
                throw new DomainException("Document is required");
            }
            String documentValue = company.getDocument().value();
            if (repository.existsByDocument(documentValue)) {
                throw new CompanyAlreadyExistsException("Company with document already exists: " + documentValue);
            }

            if (company.getSlug() == null || company.getSlug().isBlank()) {
                if (company.getTradeName() == null || company.getTradeName().isBlank()) {
                    throw new DomainException("tradeName is required for slug generation");
                }
                String baseSlug = SlugUtils.slugify(company.getTradeName());
                String uniqueSlug = SlugUtils.resolveUniqueSlug(baseSlug, repository::existsBySlug);
                company.setSlug(uniqueSlug);
            } else {
                String slug = company.getSlug().trim().toLowerCase();
                if (!SlugUtils.isValidSlug(slug)) {
                    throw new DomainException("Invalid slug pattern: " + slug);
                }
                String uniqueSlug = SlugUtils.resolveUniqueSlug(slug, repository::existsBySlug);
                company.setSlug(uniqueSlug);
            }

            if (company.getStatus() == null) {
                company.setStatus(CompanyStatus.PENDING_APPROVAL);
            }

            if (company.getCreatedBy() == null) {
                UUID ctxCompanyId = CompanyContext.getCurrentCompanyId();
                if (ctxCompanyId != null) {
                    company.setCreatedBy(ctxCompanyId);
                }
            }

            CompanyEntity entity = CompanyDomainMapper.getInstance().toEntity(company);
            CompanyEntity saved = repository.save(entity);

            // BE-04 (bug acl-seed-tenant-no-root): the tenant root is provisioned in the
            // SAME transaction as the company row, so a tenant can never be persisted
            // without a root (which used to make the Drive answer 503 ROOT_REPAIR_REQUIRED
            // forever). Fail-closed: a provisioning failure propagates and rolls the
            // company back. No ACL grant here -- RootGrantSeeder owns grants, and a brand
            // new tenant has no subject to grant to yet.
            rootProvisioner.provisionRoot(saved.getId());

            logger.info("Company created companyId={} rootProvisioned=true", saved.getId());
            recordAudit(AuditAction.COMPANY_CREATED, saved.getId(), saved.getId(), "{}");
            return CompanyDomainMapper.getInstance().toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error creating company", e);
            throw new BaseException("Error creating company", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Company update(Company company) throws BaseException {
        try {
            if (company.getId() == null) {
                throw new DomainException("Company id is required for update");
            }
            validateWebsite(company.getWebsite());
            requireCompanyWithinCallerTenant(company.getId());

            CompanyEntity existing = repository.findById(company.getId())
                    .orElseThrow(COMPANY_NOT_FOUND);

            if (company.getSlug() != null && !company.getSlug().equals(existing.getSlug())) {
                throw new CompanyImmutableFieldException("Slug is immutable");
            }
            String incomingDoc = company.getDocument() != null ? company.getDocument().value() : null;
            if (incomingDoc != null && !incomingDoc.equals(existing.getDocument())) {
                throw new CompanyImmutableFieldException("Document is immutable");
            }

            // preserve immutable fields explicitly
            company.setSlug(existing.getSlug());
            if (existing.getDocument() != null && company.getDocument() == null) {
                company.setDocument(br.com.fusionlf.ecm.commons.api.vo.Document.of(existing.getDocument()));
            }
            if (company.getStatus() == null) {
                company.setStatus(existing.getStatus());
            }
            if (company.getType() == null) {
                company.setType(existing.getType());
            }

            CompanyEntity entity = CompanyDomainMapper.getInstance().toEntity(company);
            entity.setCreatedAt(existing.getCreatedAt());
            entity.setCreatedBy(existing.getCreatedBy());

            CompanyEntity updated = repository.update(entity);
            recordAudit(AuditAction.COMPANY_UPDATED, updated.getId(), updated.getId(), "{}");
            return CompanyDomainMapper.getInstance().toDomain(updated);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error updating company {}", company.getId(), e);
            throw new BaseException("Error updating company", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Company delete(Company entity) throws BaseException {
        throw new IllegalArgumentException("Company cannot be deleted, only deactivated");
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<Company> findAll() throws BaseException {
        try {
            Iterable<CompanyEntity> list = repository.findAll();
            return CompanyDomainMapper.getInstance().toIterableDomain(list);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error fetching companies", e);
            throw new BaseException("Error fetching companies", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<Company> findAll(Pageable pageable) throws BaseException {
        try {
            Page<CompanyEntity> page = repository.findAll(pageable);
            return page.map(entity -> CompanyDomainMapper.getInstance().toDomain(entity));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error fetching companies paginated", e);
            throw new BaseException("Error fetching companies", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Company findById(UUID id) throws BaseException {
        try {
            requireCompanyWithinCallerTenant(id);
            CompanyEntity entity = repository.findById(id)
                    .orElseThrow(COMPANY_NOT_FOUND);
            return CompanyDomainMapper.getInstance().toDomain(entity);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error finding company by id {}", id, e);
            throw new BaseException("Error finding company", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Company findBySlug(String slug) throws BaseException {
        try {
            CompanyEntity entity = repository.findBySlug(slug)
                    .orElseThrow(() -> new ObjectNotFoundException("Company not found by slug: " + slug));
            requireCompanyWithinCallerTenant(entity.getId());
            return CompanyDomainMapper.getInstance().toDomain(entity);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error finding company by slug {}", slug, e);
            throw new BaseException("Error finding company by slug", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Company findByDocument(String document) throws BaseException {
        try {
            String doc = document.replaceAll("[^0-9A-Za-z]", "").toUpperCase();
            CompanyEntity entity = repository.findByDocument(doc)
                    .orElseThrow(() -> new ObjectNotFoundException("Company not found by document: " + document));
            requireCompanyWithinCallerTenant(entity.getId());
            return CompanyDomainMapper.getInstance().toDomain(entity);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error finding company by document", e);
            throw new BaseException("Error finding company by document", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public Company patchStatus(UUID id, CompanyStatus status, String reason) throws BaseException {
        try {
            if (status == null) {
                throw new DomainException("Status is required");
            }
            requireCompanyWithinCallerTenant(id);
            CompanyEntity entity = repository.findById(id)
                    .orElseThrow(COMPANY_NOT_FOUND);
            entity.setStatus(status);
            CompanyEntity updated = repository.update(entity);
            logger.info("Company {} status patched to {} reason={}", id, status, reason);
            recordAudit(AuditAction.COMPANY_UPDATED, updated.getId(), updated.getId(),
                    "{\"status\":\"" + status.name() + "\"}");
            return CompanyDomainMapper.getInstance().toDomain(updated);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error patching status for company {}", id, e);
            throw new BaseException("Error patching company status", e);
        }
    }

    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Page<Company> findAll(CompanyFilter filter, Pageable pageable) throws BaseException {
        try {
            org.springframework.data.jpa.domain.Specification<CompanyEntity> spec =
                    br.com.fusionlf.ecm.company.impl.specification.CompanySpecification.createFilter(filter);
            // acl-global-row-scope (I-3): the same guard, on the path that has no single row to
            // refuse. `if (current != null)` used to be the whole decision, so a caller with a role
            // and no tenant got the WHOLE table instead of a refusal — a third spelling of the
            // invariant, failing open in the same place. `requireResolvedCallerTenant` is the
            // fail-closed half of the one guard; the narrowing itself is the specification.
            if (!GlobalRowScope.isPlatformScope()) {
                GlobalRowScope.requireResolvedCallerTenant(COMPANY_NOT_FOUND);
                UUID current = CompanyContext.getCurrentCompanyId();
                spec = spec.and((root, query, cb) -> cb.equal(root.get("id"), current));
            }
            Page<CompanyEntity> page = repository.findAll(spec, pageable);
            return page.map(entity -> CompanyDomainMapper.getInstance().toDomain(entity));
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            logger.error("Error finding companies with filter", e);
            throw new BaseException("Error finding companies with filter", e);
        }
    }

    /**
     * acl-global-row-scope (I-3): the scope guard of the {@code company} row, delegated to the
     * single guard of the system ({@link GlobalRowScope}) — the same decision
     * {@code UserServiceImpl} takes for the {@code app_user} row.
     *
     * <p>{@code company} is a global row too: the row's own id <b>is</b> the tenant, and the
     * caller's tenant is a claim. So "is this row mine" is a comparison, and the caller needs a
     * comparison to make. Before this, the guard was {@code if (current != null && !current.equals(targetId)) throw}:
     * it did not raise at all when the tenant was unresolved — and {@code CompanyController} is
     * deliberately NOT {@code @TenantScoped}, so a token with a role and no {@code company_id}
     * reached any {@code company} row (measured at HTTP 200 with the other tenant's legal name in
     * the body) — and it answered {@code 403} carrying the probed id, which is the response ADR-015
     * exists to forbid. {@link GlobalRowScope} makes both decisions once: platform reach,
     * fail-closed on an unresolved tenant, and a refusal shaped exactly like "absent".</p>
     */
    private void requireCompanyWithinCallerTenant(UUID targetId) {
        GlobalRowScope.requireWithinCallerTenant(targetId,
                (callerCompanyId, companyId) -> callerCompanyId.equals(companyId),
                COMPANY_NOT_FOUND);
    }

    void validateWebsite(String website) {
        if (website == null || website.isBlank()) {
            return;
        }
        if (!website.startsWith("https://")) {
            throw new DomainException("Website must start with https://");
        }
        if (website.length() > 512) {
            throw new DomainException("Website too long");
        }
        try {
            URI uri = new URI(website);
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new DomainException("Website host is invalid: " + website);
            }
            // Block private IPs and loopback
            if (isPrivateHost(host)) {
                throw new BaseException("Website host resolves to private/restricted IP: " + host, new IllegalArgumentException(host), HttpStatus.BAD_REQUEST);
            }
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Website URL is invalid: " + website);
        }
    }

    private boolean isPrivateHost(String host) {
        try {
            // direct IP literal check
            if (host.matches("^\\d{1,3}(\\.\\d{1,3}){3}$") || host.contains(":")) {
                InetAddress addr = InetAddress.getByName(host);
                return addr.isAnyLocalAddress() || addr.isLoopbackAddress()
                        || addr.isLinkLocalAddress() || addr.isSiteLocalAddress()
                        || isPrivateIpv4(addr);
            }
            // try resolve domain - if resolves to private, block; if not resolvable, allow
            InetAddress addr = InetAddress.getByName(host);
            return addr.isLoopbackAddress() || addr.isSiteLocalAddress()
                    || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()
                    || isPrivateIpv4(addr) || host.equalsIgnoreCase("localhost")
                    || host.equals("0.0.0.0");
        } catch (Exception e) {
            // UnknownHost -> not private (allow), DNS may be external
            return false;
        }
    }

    private boolean isPrivateIpv4(InetAddress addr) {
        byte[] bytes = addr.getAddress();
        if (bytes.length != 4) {
            return false;
        }
        int b0 = bytes[0] & 0xFF;
        int b1 = bytes[1] & 0xFF;
        if (b0 == 10) return true;
        if (b0 == 172 && b1 >= 16 && b1 <= 31) return true;
        if (b0 == 192 && b1 == 168) return true;
        if (b0 == 169 && b1 == 254) return true;
        if (b0 == 127) return true;
        return false;
    }

    private String resolveClientIp() {
        try {
            ServletRequestAttributes attrs =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest request = attrs.getRequest();
                String forwarded = request.getHeader("X-Forwarded-For");
                if (forwarded != null && !forwarded.isBlank()) {
                    String first = forwarded.split(",")[0].trim();
                    if (!first.isBlank()) {
                        return first;
                    }
                }
                String realIp = request.getHeader("X-Real-IP");
                if (realIp != null && !realIp.isBlank()) {
                    return realIp.trim();
                }
                String remoteAddr = request.getRemoteAddr();
                if (remoteAddr != null && !remoteAddr.isBlank()) {
                    return remoteAddr;
                }
            }
        } catch (Exception e) {
            logger.debug("Unable to resolve client IP, fallback to 127.0.0.1", e);
        }
        logger.warn("Client IP not resolvable from RequestContextHolder, using fallback 127.0.0.1");
        return "127.0.0.1";
    }

    private String resolveUserKey(Company company) {
        if (company.getCreatedBy() != null) {
            return company.getCreatedBy().toString();
        }
        UUID ctxCompanyId = CompanyContext.getCurrentCompanyId();
        if (ctxCompanyId != null) {
            return ctxCompanyId.toString();
        }
        try {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getName() != null && !auth.getName().isBlank()) {
                return auth.getName();
            }
        } catch (Exception e) {
            logger.debug("Unable to resolve userKey from SecurityContext", e);
        }
        return null;
    }
}
