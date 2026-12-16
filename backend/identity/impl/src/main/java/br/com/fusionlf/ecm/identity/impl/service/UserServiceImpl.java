package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.domain.GlobalBlockOrigin;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
import br.com.fusionlf.ecm.identity.api.exception.UserNotFoundException;
import br.com.fusionlf.ecm.identity.api.service.AuthenticationProvider;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import br.com.fusionlf.ecm.commons.impl.scope.GlobalRowScope;
import br.com.fusionlf.ecm.identity.impl.entity.UserEntity;
import br.com.fusionlf.ecm.identity.impl.entity.CompanyUserEntity;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import br.com.fusionlf.ecm.identity.impl.mapper.UserDomainMapper;
import br.com.fusionlf.ecm.identity.impl.repository.CompanyUserRepository;
import br.com.fusionlf.ecm.identity.impl.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class UserServiceImpl implements UserService {

    private static final Logger log = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final int MAX_PAGE_SIZE = 100;

    /**
     * The single "absent or out of scope" answer of {@code app_user} (acl-global-row-scope).
     * One supplier, used by BOTH the "no such id" path and the scope refusal, so the two responses
     * cannot drift apart: an anti-oracle held together by two literals is not an anti-oracle.
     * The body carries no id — an echoed id is what lets a tenant compare two probes and learn
     * which one exists.
     */
    private static final Supplier<BaseException> USER_NOT_FOUND =
            () -> new UserNotFoundException("User not found");

    private final UserRepository repository;
    private final CompanyUserRepository companyUserRepository;
    private final AuthenticationProvider authenticationProvider;
    private final RateLimiter rateLimiter;
    private final GlobalBlockCascader cascader;
    private final UserDomainMapper mapper;
    private final AuditRecorder auditRecorder;

    public UserServiceImpl(UserRepository repository,
                           CompanyUserRepository companyUserRepository,
                           AuthenticationProvider authenticationProvider,
                           RateLimiter rateLimiter,
                           GlobalBlockCascader cascader,
                           AuditRecorder auditRecorder) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.companyUserRepository = Objects.requireNonNull(companyUserRepository, "companyUserRepository must not be null");
        this.authenticationProvider = Objects.requireNonNull(authenticationProvider, "authenticationProvider must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.cascader = Objects.requireNonNull(cascader, "cascader must not be null");
        this.mapper = UserDomainMapper.of();
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    /**
     * COV-004: 1 audit event per persisted global-user write. No PII/secrets in details.
     * Batch 5.1: per-operation idempotency key (nonce) -- the natural action+resource key
     * collided on the second legitimate write to the same user; suppression flag keeps
     * public registration to its single COMPANY_REGISTERED row (resultCompanyId is never
     * read from CompanyContext, which is null on the registration path).
     */
    private void recordAudit(AuditAction action, UUID userId, String details) {
        if (CompanyContext.isAuditSuppressed()) {
            return;
        }
        auditRecorder.record(new AuditEventDraft(
                action, "USER", userId, AuditOutcome.SUCCESS,
                UUID.randomUUID(), action.name().toLowerCase() + ":" + userId + ":" + UUID.randomUUID(),
                action.name() + ":" + userId, details, null));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public User create(User user, String rawPassword) throws BaseException {
        try {
            if (user == null) {
                throw new DomainException("User is required");
            }
            if (user.getEmail() == null) {
                throw new DomainException("Email is required");
            }

            String lower = user.getEmail().value().trim().toLowerCase();
            Email normalized = Email.of(lower);
            user.setEmail(normalized);

            validateName(user.getName());
            validatePassword(rawPassword);

            if (repository.existsByEmailLower(lower)) {
                throw new UserAlreadyExistsException(lower, null);
            }

            user.setPasswordHash(authenticationProvider.hash(rawPassword));
            if (user.getGlobalStatus() == null) {
                user.setGlobalStatus(UserStatus.ACTIVE);
            }

            user.setCreatedAt(LocalDateTime.now());
            user.setUpdatedAt(LocalDateTime.now());

            UserEntity entity = mapper.toEntity(user);
            entity.setId(null);
            UserEntity saved;

            try {
                saved = repository.save(entity);
            } catch (DataIntegrityViolationException e) {
                throw new UserAlreadyExistsException(lower, null);
            }

            log.info("User created id={}", saved.getId());
            recordAudit(AuditAction.USER_CREATED, saved.getId(), "{}");
            return mapper.toDomain(saved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to create user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public User findById(UUID id) throws BaseException {
        try {
            if (id == null) {
                throw new DomainException("Id is required");
            }
            Optional<UserEntity> opt = repository.findById(id);
            if (opt.isEmpty()) {
                throw USER_NOT_FOUND.get();
            }
            // acl-global-row-scope (A-2): `app_user` is a GLOBAL row, so the `findById` above
            // resolves rows that belong to ANY tenant. Measured before this guard: a
            // COMPANY_ADMIN of tenant X read the whole DTO — name, e-mail, username, status — of
            // an app_user whose only membership was in tenant Y, at HTTP 200. The guard runs
            // AFTER the existence check and raises the very same exception the absent path
            // raises, so the two are byte-identical and neither echoes the id.
            requireWithinCallerTenant(id);
            return mapper.toDomain(opt.get());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to find user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public User findByEmail(String email) throws BaseException {
        try {
            if (email == null || email.isBlank()) {
                throw new DomainException("Email is required");
            }
            Optional<UserEntity> opt = repository.findByEmailLower(email.trim().toLowerCase());
            if (opt.isEmpty()) {
                throw new UserNotFoundException("User not found: " + email);
            }
            return mapper.toDomain(opt.get());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to find user: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<User> findAll(String search, UserStatus status, Pageable pageable) throws BaseException {
        try {
            Pageable capped = capPageable(pageable);
            // acl-global-row-scope (A-2): `app_user` has no tenant_id, so an unscoped list is the
            // WHOLE global table. Measured before this: a COMPANY_ADMIN of tenant X paged every
            // user of the system, PII included, and `totalElements` counted the global table
            // rather than the rows it had just filtered. A list has no single row to refuse, so
            // the guard here is `requireResolvedCallerTenant` (fail closed when the tenant is
            // unresolved) and the narrowing itself is the query: a caller with a tenant sees its
            // own members, the platform keeps the global list.
            UUID callerCompanyId = null;
            if (!GlobalRowScope.isPlatformScope()) {
                GlobalRowScope.requireResolvedCallerTenant(USER_NOT_FOUND);
                callerCompanyId = CompanyContext.getCurrentCompanyId();
            }
            Page<UserEntity> page = repository.findInScopeOf(callerCompanyId, search, status, capped);
            return new PageImpl<>(page.getContent().stream().map(mapper::toDomain).toList(),
                    capped, page.getTotalElements());
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to list users: " + e.getMessage(), e);
        }
    }

    @Override
    @Transactional
    public User update(UUID id, String name, String username) throws BaseException {
        try {
            if (id == null) {
                throw new DomainException("Id is required");
            }

            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw USER_NOT_FOUND.get();
            }

            // acl-user-update-cross-tenant: `app_user` is a GLOBAL row (it has no tenant_id;
            // the tenancy lives in `company_user`), so the `findById` above resolves rows that
            // belong to ANY tenant. Without this guard a COMPANY_ADMIN of tenant X renamed an
            // app_user whose only membership was in tenant Y — measured at HTTP 200 with the row
            // changed in the database. It is strictly before the first mutation, so a refused
            // rename writes nothing at all.
            requireWithinCallerTenant(id);

            UserEntity userBeforeUpdate = userSaved.get();
            // C-11 / LG-005 (§7.3): recusa sem efeito sobre tombstone; depois do guard de
            // tenant para não transformar sondagem cross-tenant em 403 (anti-oráculo preservado).
            if (userBeforeUpdate.getGlobalStatus() == UserStatus.ERASED) {
                throw new UserInactiveException();
            }
            if (name != null) {
                validateName(name);
                userBeforeUpdate.setName(name);
            }
            if (username != null) {
                userBeforeUpdate.setUsername(username.trim());
            }

            UserEntity userAfterSaved = repository.update(userBeforeUpdate);
            recordAudit(AuditAction.USER_UPDATED, userAfterSaved.getId(), "{}");
            return mapper.toDomain(userAfterSaved);
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to update user: " + e.getMessage(), e);
        }
    }

    /**
     * Possession guard for a read or a write on the <b>global</b> {@code app_user} row, delegated
     * to the single scope guard of the system ({@link GlobalRowScope}) — the same decision that
     * {@code CompanyServiceImpl} takes for the {@code company} row.
     *
     * <p>What the guard decides, once, for every caller: {@code PLATFORM_ADMIN} keeps global
     * reach; a caller with no resolved tenant is <b>refused</b> (fail closed); anything else must
     * have a {@code company_user} membership in the caller's own tenant. The refusal is the
     * {@link #USER_NOT_FOUND} answer — the very one the "no such id" path raises — so a tenant
     * cannot tell "this id belongs to another tenant" from "this id does not exist", and neither
     * body echoes the id back.</p>
     *
     * <p>The membership is what is checked, not the role: a person with a membership in several
     * tenants is in scope for <b>each</b> of them, which is the case an over-strict reading
     * (single-membership) would break. A target with no membership at all is in scope for nobody
     * but the platform.</p>
     */
    private void requireWithinCallerTenant(UUID userId) {
        GlobalRowScope.requireWithinCallerTenant(userId,
                companyUserRepository::existsByCompanyIdAndUserId,
                USER_NOT_FOUND);
    }

    /**
     * Global block with cascade (SPEC B): the account goes {@code BLOCKED_GLOBAL} and every
     * {@code ACTIVE} membership of the user — in <b>every</b> tenant, not just the admin ones —
     * goes {@code SUSPENDED} with provenance {@code GLOBAL_BLOCK}, one company chunk after the
     * other inside this same transaction, so the account and its memberships never diverge.
     *
     * <p>Only effective transitions write: a membership that is already {@code SUSPENDED}
     * (or {@code BLOCKED}, {@code REMOVED}, pending) is left untouched — no remark, no audit,
     * no event. Each transitioned membership appends one durable
     * {@code IDENTITY_GLOBAL_BLOCK} audit row (origin {@code RUNTIME} + tenant) and publishes
     * one event. This method never touches folders, grants or the P0 root latch.</p>
     */
    @Override
    @Transactional
    public void blockGlobal(UUID id, String reason) throws BaseException {
        try {
            UUID requester = CompanyContext.getCurrentUserId();
            String key = "block-global:" + (requester == null ? "anon" : requester);
            if (!rateLimiter.tryAcquireByIp(key)) {
                throw new TooManyRequestsException("Too many block-global requests", 60);
            }

            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw new ObjectNotFoundException("User not found: " + id);
            }

            UserEntity entity = userSaved.get();
            // C-11 / LG-005 (§7.3): nunca escrever BLOCKED_GLOBAL sobre tombstone.
            if (entity.getGlobalStatus() == UserStatus.ERASED) {
                throw new UserInactiveException();
            }
            entity.setGlobalStatus(UserStatus.BLOCKED_GLOBAL);
            repository.update(entity);

            List<CompanyUserEntity> active =
                    companyUserRepository.findActiveByUserId(id);
            java.util.Map<UUID, List<CompanyUserEntity>> byCompany = new java.util.LinkedHashMap<>();
            for (CompanyUserEntity membership : active) {
                byCompany.computeIfAbsent(membership.getCompanyId(), c -> new java.util.ArrayList<>())
                        .add(membership);
            }
            int suspended = 0;
            for (List<CompanyUserEntity> chunk : byCompany.values()) {
                for (CompanyUserEntity membership : chunk) {
                    if (cascader.cascade(membership, GlobalBlockOrigin.RUNTIME, requester)) {
                        suspended++;
                    }
                }
            }
            log.warn("User blocked globally id={} reason={} cascadedMemberships={}", id, reason, suspended);
            recordAudit(AuditAction.USER_UPDATED, id,
                    "{\"globalStatus\":\"BLOCKED_GLOBAL\",\"cascadedMemberships\":" + suspended + "}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to block user: " + e.getMessage(), e);
        }
    }

    /**
     * Restores the account only (SPEC B): the {@code app_user} row goes back to
     * {@code ACTIVE} and <b>no membership is touched</b> — a {@code SUSPENDED} membership stays
     * {@code SUSPENDED} until an explicit membership-level decision re-admits it. Lifting a
     * global block must never silently re-open every tenant the person belonged to.
     */
    @Override
    @Transactional
    public void unblockGlobal(UUID id) throws BaseException {
        try {
            Optional<UserEntity> userSaved = repository.findById(id);
            if (userSaved.isEmpty()) {
                throw new UserNotFoundException("User not found: " + id);
            }

            UserEntity userBeforeUpdate = userSaved.get();
            // C-11 / LG-005 (§7.3): este é o caminho REAL de ressurreição (seta ACTIVE
            // incondicionalmente). A guarda corre antes do setter — nenhum ERASED → ACTIVE.
            if (userBeforeUpdate.getGlobalStatus() == UserStatus.ERASED) {
                throw new UserInactiveException();
            }
            userBeforeUpdate.setGlobalStatus(UserStatus.ACTIVE);
            repository.update(userBeforeUpdate);
            log.info("User unblocked globally id={}", id);
            recordAudit(AuditAction.USER_UPDATED, id,
                    "{\"globalStatus\":\"ACTIVE\"}");
        } catch (BaseException e) {
            throw e;
        } catch (Exception e) {
            throw new DomainException("Failed to unblock user: " + e.getMessage(), e);
        }
    }

    private void validateName(String name) {
        if (name == null || name.trim().length() < 2 || name.trim().length() > 120) {
            throw new DomainException("Name size must be 2..120");
        }
    }

    private void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < 8 || rawPassword.length() > 128) {
            throw new DomainException("Password size must be 8..128");
        }
    }

    private Pageable capPageable(Pageable pageable) {
        if (pageable == null) {
            return PageRequest.of(0, 20);
        }
        int size = Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        return PageRequest.of(pageable.getPageNumber(), size, pageable.getSort());
    }
}
