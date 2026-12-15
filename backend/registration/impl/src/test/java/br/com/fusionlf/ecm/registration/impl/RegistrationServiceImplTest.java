package br.com.fusionlf.ecm.registration.impl;

import br.com.fusionlf.ecm.audit.api.domain.AuditAction;
import br.com.fusionlf.ecm.audit.api.service.AuditEventDraft;
import br.com.fusionlf.ecm.audit.api.service.AuditRecorder;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.service.CompanyUserService;
import br.com.fusionlf.ecm.identity.api.service.TokenIssuer;
import br.com.fusionlf.ecm.identity.api.service.UserService;
import br.com.fusionlf.ecm.accesscontrol.api.service.RootGrantSeeder;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class RegistrationServiceImplTest {

    @Mock
    private CompanyService companyService;

    @Mock
    private UserService userService;

    @Mock
    private CompanyUserService companyUserService;

    @Mock
    private TokenIssuer tokenIssuer;

    @Mock
    private RegistrationRateLimiter rateLimiter;

    @Mock
    private RootGrantSeeder rootGrantSeeder;

    @Mock
    private AuditRecorder auditRecorder;

    @InjectMocks
    private RegistrationServiceImpl service;

    private Company fakeCompany() {
        Company company = new Company();
        company.setLegalName("Acme Corporation Ltda");
        company.setTradeName("Acme Corp");
        company.setDocument(Document.of("52998224725"));
        company.setSlug("acme-corp");
        return company;
    }

    private User fakeAdmin() {
        User admin = new User();
        admin.setName("Root Admin");
        admin.setEmail(Email.of("root@acme.example.com"));
        return admin;
    }

    private void stubHappy(UUID companyId, UUID userId, UUID membershipId) {
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        savedCompany.setStatus(CompanyStatus.ACTIVE);
        User savedUser = fakeAdmin();
        savedUser.setId(userId);
        savedUser.setGlobalStatus(UserStatus.ACTIVE);
        CompanyUser membership = new CompanyUser();
        membership.setId(membershipId);
        membership.setCompanyId(companyId);
        membership.setUserId(userId);
        membership.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doReturn(savedUser).when(userService).create(any(User.class), anyString());
        doReturn(membership).when(companyUserService).createDirect(eq(companyId), eq(userId), anyList(), any());
    }

    @Test
    void whenRegister_thenReturnSuccessWithActiveCompanyAndAdminRole() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        stubHappy(companyId, userId, membershipId);
        doReturn("signed-jwt").when(tokenIssuer).generateToken(any(User.class), any(CompanyUser.class), anyList());

        RegistrationResult result = service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1");

        assertThat(result.company().getId()).isEqualTo(companyId);
        assertThat(result.company().getStatus()).isEqualTo(CompanyStatus.ACTIVE);
        assertThat(result.userId()).isEqualTo(userId);
        assertThat(result.companyUserId()).isEqualTo(membershipId);
        assertThat(result.token().accessToken()).isEqualTo("signed-jwt");
        assertThat(result.token().tokenType()).isEqualTo("Bearer");
        assertThat(result.token().expiresIn()).isEqualTo(900L);
        assertThat(result.token().companyId()).isEqualTo(companyId);
        assertThat(result.token().roles()).containsExactly("COMPANY_ADMIN");
    }

    @Test
    void whenRegister_thenSeedRootAfterMembershipAndBeforeToken() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        stubHappy(companyId, userId, membershipId);

        service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1");

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(
                companyUserService, rootGrantSeeder, tokenIssuer);
        order.verify(companyUserService).createDirect(eq(companyId), eq(userId), anyList(), any());
        order.verify(rootGrantSeeder).seedRoot(companyId, membershipId);
        order.verify(tokenIssuer).generateToken(any(User.class), any(CompanyUser.class), anyList());
    }

    @Test
    void whenRegister_thenForceActiveRegardlessOfInput() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        stubHappy(companyId, userId, UUID.randomUUID());

        Company input = fakeCompany();
        input.setStatus(null);
        RegistrationResult result = service.register(input, fakeAdmin(), "Secret123", "10.0.0.1");

        assertThat(result.company().getStatus()).isEqualTo(CompanyStatus.ACTIVE);
        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        verify(companyService).create(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(CompanyStatus.ACTIVE);
    }

    @Test
    void whenRegister_thenGrantOnlyCompanyAdmin() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        stubHappy(companyId, userId, UUID.randomUUID());

        service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> rolesCaptor = ArgumentCaptor.forClass(List.class);
        verify(companyUserService).createDirect(eq(companyId), eq(userId), rolesCaptor.capture(), any());
        assertThat(rolesCaptor.getValue()).containsExactly("COMPANY_ADMIN");
    }

    @Test
    void whenRegister_withoutOptionals_thenApplyDefaultsBeforeCreate() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        stubHappy(companyId, userId, UUID.randomUUID());

        Company input = fakeCompany();
        service.register(input, fakeAdmin(), "Secret123", "10.0.0.1");

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        verify(companyService).create(captor.capture());
        Company persisted = captor.getValue();
        assertThat(persisted.getTimezone()).isEqualTo("America/Sao_Paulo");
        assertThat(persisted.getLocale()).isEqualTo("pt_BR");
        assertThat(persisted.getSettings()).isNotNull().isEmpty();
        assertThat(persisted.getType())
                .isEqualTo(br.com.fusionlf.ecm.company.api.domain.CompanyType.LEGAL_ENTITY);
        assertThat(persisted.getMainEmail().value()).isEqualTo("root@acme.example.com");
    }

    @Test
    void whenRegister_thenDuplicateDocumentThrows409() {
        doThrow(new CompanyAlreadyExistsException("Company with document already exists"))
                .when(companyService).create(any(Company.class));

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(CompanyAlreadyExistsException.class);
    }

    @Test
    void whenRegister_thenDuplicateEmailThrows409() {
        UUID companyId = UUID.randomUUID();
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doThrow(new UserAlreadyExistsException("root@acme.example.com", companyId.toString()))
                .when(userService).create(any(User.class), anyString());

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenRegister_thenConcurrentDocumentRaceMapsTo409() {
        doThrow(new DataIntegrityViolationException("duplicate key"))
                .when(companyService).create(any(Company.class));

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(CompanyAlreadyExistsException.class);
    }

    @Test
    void whenRegister_thenConcurrentEmailRaceMapsTo409() {
        UUID companyId = UUID.randomUUID();
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doThrow(new DataIntegrityViolationException("duplicate key"))
                .when(userService).create(any(User.class), anyString());

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(UserAlreadyExistsException.class);
    }

    @Test
    void whenRegister_thenShortPasswordThrows400() {
        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "short", "10.0.0.1"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenRegister_thenLongPasswordThrows400() {
        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "x".repeat(129), "10.0.0.1"))
                .isInstanceOf(DomainException.class);
    }

    @Test
    void whenRegister_thenRateExceededThrows429() {
        doThrow(new TooManyRequestsException("Too many registration attempts", 60))
                .when(rateLimiter).checkAllowed(anyString());

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(TooManyRequestsException.class);
    }

    @Test
    void whenRegister_thenMembershipFailureRollsBackWithoutToken() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        User savedUser = fakeAdmin();
        savedUser.setId(userId);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doReturn(savedUser).when(userService).create(any(User.class), anyString());
        doThrow(new DomainException("Role not found: COMPANY_ADMIN"))
                .when(companyUserService).createDirect(eq(companyId), eq(userId), anyList(), any());

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Role not found");
        verify(tokenIssuer, never()).generateToken(any(), any(), any());
    }

    @Test
    void whenRegister_thenRootSeedFailureStopsTokenGeneration() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        stubHappy(companyId, userId, membershipId);
        doThrow(new DomainException("Root seed failed"))
                .when(rootGrantSeeder).seedRoot(companyId, membershipId);

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("Root seed failed");

        verify(tokenIssuer, never()).generateToken(any(), any(), any());
    }

    @Test
    void whenRegister_thenExplicitDuplicateSlugResolvesToSuffixed() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        savedCompany.setSlug("acme-corp-2");
        savedCompany.setStatus(CompanyStatus.ACTIVE);
        User savedUser = fakeAdmin();
        savedUser.setId(userId);
        CompanyUser membership = new CompanyUser();
        membership.setId(UUID.randomUUID());
        membership.setCompanyId(companyId);
        membership.setUserId(userId);
        membership.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doReturn(savedUser).when(userService).create(any(User.class), anyString());
        doReturn(membership).when(companyUserService).createDirect(eq(companyId), eq(userId), anyList(), any());
        doReturn("signed-jwt").when(tokenIssuer).generateToken(any(User.class), any(CompanyUser.class), anyList());

        Company input = fakeCompany();
        input.setSlug("acme-corp");
        RegistrationResult result = service.register(input, fakeAdmin(), "Secret123", "10.0.0.1");

        assertThat(result.company().getSlug()).isEqualTo("acme-corp-2");
    }

    @Test
    void whenRegister_thenJwtSignatureValidWithCompanyIdAndRoles() {
        RegistrationServiceImpl realService = new RegistrationServiceImpl(
                companyService, userService, companyUserService, rootGrantSeeder,
                new br.com.fusionlf.ecm.identity.impl.infra.jwt.JwtProvider(null, null),
                new RegistrationRateLimiter(), auditRecorder);
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        Company savedCompany = fakeCompany();
        savedCompany.setId(companyId);
        savedCompany.setStatus(CompanyStatus.ACTIVE);
        User savedUser = fakeAdmin();
        savedUser.setId(userId);
        CompanyUser membership = new CompanyUser();
        membership.setId(membershipId);
        membership.setCompanyId(companyId);
        membership.setUserId(userId);
        membership.setStatus(CompanyUserStatus.ACTIVE);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        doReturn(savedUser).when(userService).create(any(User.class), anyString());
        doReturn(membership).when(companyUserService).createDirect(eq(companyId), eq(userId), anyList(), any());

        RegistrationResult result =
                realService.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.5");

        com.auth0.jwt.interfaces.DecodedJWT decoded =
                com.auth0.jwt.JWT.decode(result.token().accessToken());
        assertThat(decoded.getClaim("company_id").asString()).isEqualTo(companyId.toString());
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaim("roles").asList(String.class)).containsExactly("COMPANY_ADMIN");
        assertThat(result.token().companyId()).isEqualTo(companyId);
    }

    // COV-007 registration: COMPANY_REGISTERED with the RESULT companyId, never the
    // ThreadLocal manipulated for createDirect; actors stay NULL in the recorder impl.

    @Test
    void whenRegisterAudit_thenRecordsRegisteredWithResultCompany() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        stubHappy(companyId, userId, membershipId);
        doReturn("signed-jwt").when(tokenIssuer).generateToken(any(User.class), any(CompanyUser.class), anyList());

        service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1");

        ArgumentCaptor<AuditEventDraft> captor = ArgumentCaptor.forClass(AuditEventDraft.class);
        verify(auditRecorder).record(captor.capture());
        AuditEventDraft draft = captor.getValue();
        assertThat(draft.action()).isEqualTo(AuditAction.COMPANY_REGISTERED);
        assertThat(draft.resourceType()).isEqualTo("COMPANY");
        assertThat(draft.resourceId()).isEqualTo(companyId);
        assertThat(draft.companyId()).isEqualTo(companyId);
        assertThat(draft.details()).contains(userId.toString(), membershipId.toString());
        assertThat(draft.details()).doesNotContain("password", "Secret123", "root@acme");
        // the ThreadLocal used for createDirect was cleared before the audit write
        assertThat(br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.getCurrentCompanyId()).isNull();
        // Batch 5.1 (red-1): exactly one record call and suppression cleared afterwards.
        verify(auditRecorder, org.mockito.Mockito.times(1)).record(any());
        assertThat(br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.isAuditSuppressed()).isFalse();
    }

    // Batch 5.1 (red-1): nested services observe suppression during the composite flow;
    // a failing user write records 0 rows (the IT proves the rollback erases the rest).

    @Test
    void whenRegister_thenNestedWritesSuppressedAndFailureRecordsNothing() {
        UUID companyId = UUID.randomUUID(); UUID userId = UUID.randomUUID();
        Company savedCompany = fakeCompany(); savedCompany.setId(companyId);
        doReturn(savedCompany).when(companyService).create(any(Company.class));
        org.mockito.Mockito.doAnswer(invocation -> {
            assertThat(br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.isAuditSuppressed())
                    .as("nested write runs suppressed").isTrue();
            throw new br.com.fusionlf.ecm.commons.api.exceptions.DomainException("user write failed");
        }).when(userService).create(any(User.class), anyString());

        assertThatThrownBy(() -> service.register(fakeCompany(), fakeAdmin(), "Secret123", "10.0.0.1"))
                .isInstanceOf(br.com.fusionlf.ecm.commons.api.exceptions.DomainException.class);
        verify(auditRecorder, org.mockito.Mockito.never()).record(any());
        assertThat(br.com.fusionlf.atlas.ecm.impl.context.CompanyContext.isAuditSuppressed()).isFalse();
    }

}
