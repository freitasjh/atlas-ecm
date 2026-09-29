package br.com.fusionlf.atlas.ecm.impl.filter;

import br.com.fusionlf.atlas.ecm.impl.context.CompanyContext;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyContextFilterTest {

    private final CompanyContextFilter filter = new CompanyContextFilter();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        CompanyContext.clear();
    }

    @Test
    void whenJwtPrincipalWithClaims_thenContextPopulatedFromToken() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        StubJwtPrincipal principal = new StubJwtPrincipal(
                userId.toString(), companyId.toString(), List.of("COMPANY_ADMIN"));
        TestingAuthenticationToken auth = new TestingAuthenticationToken(principal, null, "COMPANY_ADMIN");
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);

        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyId).isEqualTo(companyId);
        assertThat(chain.seenUserId).isEqualTo(userId);
        assertThat(chain.seenRoles).contains("COMPANY_ADMIN");
        assertThat(CompanyContext.getCurrentCompanyId()).isNull();
    }

    @Test
    void whenJwtPrincipalWithCompanyUserId_thenContextPopulatedFromToken() throws Exception {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        StubJwtPrincipal principal = new StubJwtPrincipal(
                userId.toString(), companyId.toString(), companyUserId.toString(), List.of("COMPANY_ADMIN"));
        TestingAuthenticationToken auth = new TestingAuthenticationToken(principal, null, "COMPANY_ADMIN");
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);

        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyId).isEqualTo(companyId);
        assertThat(chain.seenUserId).isEqualTo(userId);
        assertThat(chain.seenCompanyUserId).isEqualTo(companyUserId);
        assertThat(chain.seenRoles).contains("COMPANY_ADMIN");
        assertThat(CompanyContext.getCurrentCompanyUserId()).isNull();
    }

    @Test
    void whenRequestWithoutCompanyUserId_thenGetterNullWithoutNpe() throws Exception {
        StubJwtPrincipal principal = new StubJwtPrincipal(
                UUID.randomUUID().toString(), UUID.randomUUID().toString(), List.of());
        TestingAuthenticationToken auth = new TestingAuthenticationToken(principal, null);
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);

        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyUserId).isNull();
    }

    @Test
    void whenTwoRequestsDifferentTenantsSameThread_thenNoResidue() throws Exception {
        UUID firstCompanyUserId = UUID.randomUUID();
        StubJwtPrincipal first = new StubJwtPrincipal(UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), firstCompanyUserId.toString(), List.of("COMPANY_ADMIN"));
        TestingAuthenticationToken firstAuth = new TestingAuthenticationToken(first, null, "COMPANY_ADMIN");
        firstAuth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(firstAuth);

        CapturingChain firstChain = new CapturingChain();
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), firstChain);
        assertThat(firstChain.seenCompanyUserId).isEqualTo(firstCompanyUserId);
        assertThat(CompanyContext.getCurrentCompanyUserId()).isNull();

        StubJwtPrincipal second = new StubJwtPrincipal(UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), List.of());
        TestingAuthenticationToken secondAuth = new TestingAuthenticationToken(second, null);
        secondAuth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(secondAuth);

        CapturingChain secondChain = new CapturingChain();
        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), secondChain);

        assertThat(secondChain.seenCompanyUserId).isNull();
        assertThat(CompanyContext.getCurrentCompanyUserId()).isNull();
        assertThat(CompanyContext.getCurrentCompanyId()).isNull();
    }

    @Test
    void whenHeaderPresent_thenHeaderIgnoredAndTokenWins() throws Exception {
        UUID tokenCompany = UUID.randomUUID();
        UUID headerCompany = UUID.randomUUID();
        StubJwtPrincipal principal = new StubJwtPrincipal(
                UUID.randomUUID().toString(), tokenCompany.toString(), List.of());
        TestingAuthenticationToken auth = new TestingAuthenticationToken(principal, null);
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Company-Id", headerCompany.toString());
        request.addHeader("X-User-Id", UUID.randomUUID().toString());
        CapturingChain chain = new CapturingChain();

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyId).isEqualTo(tokenCompany);
        assertThat(chain.seenCompanyId).isNotEqualTo(headerCompany);
    }

    @Test
    void whenNoAuthentication_thenContextEmpty() throws Exception {
        SecurityContextHolder.clearContext();
        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyId).isNull();
        assertThat(chain.seenUserId).isNull();
        assertThat(chain.seenRoles).isEmpty();
    }

    @Test
    void whenInvalidCompanyIdClaim_thenContextEmptyWithoutThrowing() throws Exception {
        StubJwtPrincipal principal = new StubJwtPrincipal("not-a-uuid", "not-a-uuid", List.of());
        TestingAuthenticationToken auth = new TestingAuthenticationToken(principal, null);
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);
        CapturingChain chain = new CapturingChain();

        filter.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);

        assertThat(chain.seenCompanyId).isNull();
        assertThat(chain.seenUserId).isNull();
    }

    static class CapturingChain implements FilterChain {
        UUID seenCompanyId;
        UUID seenUserId;
        UUID seenCompanyUserId;
        List<String> seenRoles;

        @Override
        public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
            seenCompanyId = CompanyContext.getCurrentCompanyId();
            seenUserId = CompanyContext.getCurrentUserId();
            seenCompanyUserId = CompanyContext.getCurrentCompanyUserId();
            seenRoles = CompanyContext.getCurrentRoles();
        }
    }

    static class StubClaim {
        private final Object value;

        StubClaim(Object value) {
            this.value = value;
        }

        public String asString() {
            return value == null ? null : value.toString();
        }

        @SuppressWarnings("unused")
        public <T> List<T> asList(Class<T> type) {
            if (value instanceof List<?> list) {
                return list.stream().map(type::cast).toList();
            }
            return List.of();
        }
    }

    static class StubJwtPrincipal {
        private final String subject;
        private final String companyId;
        private final String companyUserId;
        private final List<String> roles;

        StubJwtPrincipal(String subject, String companyId, List<String> roles) {
            this(subject, companyId, null, roles);
        }

        StubJwtPrincipal(String subject, String companyId, String companyUserId, List<String> roles) {
            this.subject = subject;
            this.companyId = companyId;
            this.companyUserId = companyUserId;
            this.roles = roles;
        }

        @SuppressWarnings("unused")
        public StubClaim getClaim(String name) {
            return switch (name) {
                case "company_id", "companyId" -> new StubClaim(companyId);
                case "company_user_id", "companyUserId" -> new StubClaim(companyUserId);
                case "roles" -> new StubClaim(roles);
                default -> new StubClaim(null);
            };
        }

        @SuppressWarnings("unused")
        public String getSubject() {
            return subject;
        }

        @Override
        public String toString() {
            return subject;
        }
    }
}
