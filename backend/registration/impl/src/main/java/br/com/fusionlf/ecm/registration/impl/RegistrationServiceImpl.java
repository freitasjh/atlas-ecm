package br.com.fusionlf.ecm.registration.impl;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.domain.AuditOutcome;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.Role;
import br.com.fusionlf.ecm.identity.api.domain.RoleType;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.identity.api.service.TokenIssuer;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.registration.api.service.RegistrationDefaults;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.api.service.RegistrationService;
import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class RegistrationServiceImpl implements RegistrationService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationServiceImpl.class);

    static final String ADMIN_ROLE = "COMPANY_ADMIN";
    private static final long TOKEN_EXPIRES_IN = 900L;

    private final CompanyService companyService;
    private final UserService userService;
    private final CompanyUserService companyUserService;
    private final RootGrantSeeder rootGrantSeeder;
    private final TokenIssuer tokenIssuer;
    private final RegistrationRateLimiter rateLimiter;
    private final AuditRecorder auditRecorder;

    public RegistrationServiceImpl(CompanyService companyService,
                                   UserService userService,
                                   CompanyUserService companyUserService,
                                   RootGrantSeeder rootGrantSeeder,
                                   TokenIssuer tokenIssuer,
                                   RegistrationRateLimiter rateLimiter,
                                   AuditRecorder auditRecorder) {
        this.companyService = Objects.requireNonNull(companyService, "companyService must not be null");
        this.userService = Objects.requireNonNull(userService, "userService must not be null");
        this.companyUserService = Objects.requireNonNull(companyUserService, "companyUserService must not be null");
        this.rootGrantSeeder = Objects.requireNonNull(rootGrantSeeder, "rootGrantSeeder must not be null");
        this.tokenIssuer = Objects.requireNonNull(tokenIssuer, "tokenIssuer must not be null");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
        this.auditRecorder = Objects.requireNonNull(auditRecorder, "auditRecorder must not be null");
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public RegistrationResult register(Company company, User admin, String rawPassword, String clientIp) throws BaseException {
        try {
            // Batch 5.1 (red-1): nested writes (COMPANY_CREATED / USER_CREATED /
            // COMPANY_USER_CREATED) are suppressed for the whole composite flow; the
            // single COMPANY_REGISTERED row below is the only audit line of a successful
            // registration. Cleared in finally so a failed registration never leaks it.
            CompanyContext.suppressAudit();
            rateLimiter.checkAllowed(clientIp);
            if (company == null) {
                throw new DomainException("company is required");
            }
            if (admin == null) {
                throw new DomainException("admin is required");
            }
            validatePassword(rawPassword);
            applyRegistrationDefaults(company, admin);
            company.setStatus(CompanyStatus.ACTIVE);

            Company savedCompany;
            try {
                savedCompany = companyService.create(company);
            } catch (DataIntegrityViolationException e) {
                throw new CompanyAlreadyExistsException("Company already exists");
            } catch (BaseException e) {
                throw mapConcurrencyConflict(e, "Company already exists");
            }

            User savedUser;
            try {
                savedUser = userService.create(admin, rawPassword);
            } catch (DataIntegrityViolationException e) {
                throw new UserAlreadyExistsException("User already exists", savedCompany.getId().toString());
            } catch (BaseException e) {
                throw mapConcurrencyConflict(e, "User already exists: companyId=" + savedCompany.getId());
            }

            CompanyUser membership;
            CompanyContext.set(savedCompany.getId(), savedUser.getId(), List.of(ADMIN_ROLE));
            try {
                membership = companyUserService.createDirect(
                        savedCompany.getId(), savedUser.getId(), List.of(ADMIN_ROLE), null);
            } finally {
                CompanyContext.clear();
            }

            rootGrantSeeder.seedRoot(savedCompany.getId(), membership.getId());

            Role adminRole = new Role();
            adminRole.setCode(ADMIN_ROLE);
            adminRole.setType(RoleType.COMPANY);
            String jwt = tokenIssuer.generateToken(savedUser, membership, List.of(adminRole));
            LoginToken token = new LoginToken(jwt, "Bearer", TOKEN_EXPIRES_IN,
                    savedUser.getId(), savedCompany.getId(), List.of(ADMIN_ROLE));

            // COV-007: companyId comes from the RESULT, never from the ThreadLocal handled
            // above for createDirect (already cleared); actors stay NULL in the recorder.
            // Runs after rootGrantSeeder.seedRoot, so a seeding failure records nothing.
            auditRecorder.record(new AuditEventDraft(
                    AuditAction.COMPANY_REGISTERED, "COMPANY", savedCompany.getId(), AuditOutcome.SUCCESS,
                    UUID.randomUUID(), "company-registered:" + savedCompany.getId() + ":" + UUID.randomUUID(),
                    "company-registered",
                    "{\"userId\":\"" + savedUser.getId() + "\",\"companyUserId\":\"" + membership.getId() + "\"}",
                    savedCompany.getId()));
            log.info("Registration success companyId={} userId={}", savedCompany.getId(), savedUser.getId());
            return new RegistrationResult(savedCompany, savedUser.getId(), membership.getId(), token);
        } catch (BaseException e) {
            log.warn("Registration failed type={}", e.getClass().getSimpleName());
            throw e;
        } catch (Exception e) {
            log.warn("Registration failed type={}", e.getClass().getSimpleName());
            throw new DomainException("Registration failed", e);
        } finally {
            CompanyContext.clearAuditSuppression();
        }
    }

    private void validatePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < 8 || rawPassword.length() > 128) {
            throw new DomainException("Password size must be 8..128");
        }
    }

    private void applyRegistrationDefaults(Company company, User admin) {
        if (company.getType() == null) {
            company.setType(CompanyType.LEGAL_ENTITY);
        }
        if (company.getMainEmail() == null && admin != null && admin.getEmail() != null) {
            company.setMainEmail(admin.getEmail());
        }
        company.setTimezone(RegistrationDefaults.normalizeTimezone(company.getTimezone()));
        company.setLocale(RegistrationDefaults.normalizeLocale(company.getLocale()));
        if (company.getSettings() == null) {
            company.setSettings(new java.util.HashMap<>());
        }
    }

    private BaseException mapConcurrencyConflict(BaseException e, String conflictMessage) {
        if (containsDataIntegrityViolation(e)) {
            if (conflictMessage.startsWith("Company")) {
                return new CompanyAlreadyExistsException(conflictMessage);
            }
            return new UserAlreadyExistsException(conflictMessage);
        }
        return e;
    }

    private boolean containsDataIntegrityViolation(Throwable e) {
        Throwable current = e;
        while (current != null) {
            if (current instanceof DataIntegrityViolationException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
