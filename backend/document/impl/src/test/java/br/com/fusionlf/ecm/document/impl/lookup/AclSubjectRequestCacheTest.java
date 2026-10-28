package br.com.fusionlf.ecm.document.impl.lookup;

import br.com.fusionlf.ecm.accesscontrol.api.domain.NodeSubject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * BE-22 — one {@link NodeSubject} resolution per request (SPEC §3.4.2, {@code RNF-MR-01(b)}).
 *
 * <p>The cache is request storage, not bean state: with a request bound to the thread the subject
 * is memoized under a tenant-scoped key, and with no request it is <b>not</b> cached at all — the
 * holder delegates straight to the supplier. The failure this rules out is a static/singleton map,
 * which would answer the next request (and the next tenant) with someone else's subject.</p>
 */
class AclSubjectRequestCacheTest {

    private static final UUID COMPANY = UUID.randomUUID();

    private final AclSubjectRequestCache cache = new AclSubjectRequestCache();
    private final AtomicInteger supplierRuns = new AtomicInteger();

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("same company twice in the same request -> supplier runs once")
    void whenSameCompanyTwiceInTheSameRequest_thenSupplierRunsOnce() {
        MockHttpServletRequest request = bindRequest();
        NodeSubject subject = subject(COMPANY);

        NodeSubject first = cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject;
        });
        NodeSubject second = cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(subject.companyUserId(), COMPANY);
        });

        assertThat(supplierRuns).hasValue(1);
        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("no request bound -> supplier runs twice and no artificial scope is created")
    void whenNoRequestContext_thenSupplierRunsTwice() {
        assertThat(RequestContextHolder.getRequestAttributes()).isNull();

        cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });
        cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });

        assertThat(supplierRuns).hasValue(2);
        assertThat(RequestContextHolder.getRequestAttributes())
                .as("the holder must not invent a request scope to be able to cache")
                .isNull();
    }

    @Test
    @DisplayName("two tenants in the same request -> two executions, never a cross-tenant reuse")
    void whenTwoCompaniesInTheSameRequest_thenSupplierRunsTwice() {
        bindRequest();
        UUID otherCompany = UUID.randomUUID();

        NodeSubject mine = cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });
        NodeSubject theirs = cache.resolve(otherCompany, () -> {
            supplierRuns.incrementAndGet();
            return subject(otherCompany);
        });

        assertThat(supplierRuns).hasValue(2);
        assertThat(mine.companyId()).isEqualTo(COMPANY);
        assertThat(theirs.companyId()).isEqualTo(otherCompany);
    }

    @Test
    @DisplayName("two sequential requests -> two executions; the first request storage is gone")
    void whenTwoRequests_thenSupplierRunsTwice() {
        bindRequest();
        cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });

        bindRequest();
        cache.resolve(COMPANY, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });

        assertThat(supplierRuns).hasValue(2);
    }

    @Test
    @DisplayName("the key is tenant-scoped: atlas.acl.subject:{companyId}")
    void whenResolved_thenStoredUnderTheCompanyScopedKey() {
        MockHttpServletRequest request = bindRequest();

        NodeSubject subject = cache.resolve(COMPANY, () -> subject(COMPANY));

        assertThat(request.getAttribute("atlas.acl.subject:" + COMPANY)).isSameAs(subject);
        assertThat(request.getAttribute("atlas.acl.subject:" + UUID.randomUUID())).isNull();
    }

    @Test
    @DisplayName("a null companyId is never used as a cache key")
    void whenCompanyIdIsNull_thenSupplierRunsTwiceAndNothingIsStored() {
        MockHttpServletRequest request = bindRequest();

        cache.resolve(null, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });
        cache.resolve(null, () -> {
            supplierRuns.incrementAndGet();
            return subject(COMPANY);
        });

        assertThat(supplierRuns).hasValue(2);
        assertThat(request.getAttributeNames().asIterator())
                .toIterable()
                .isEmpty();
    }

    private static MockHttpServletRequest bindRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private static NodeSubject subject(UUID companyId) {
        return subject(UUID.randomUUID(), companyId);
    }

    private static NodeSubject subject(UUID companyUserId, UUID companyId) {
        return new NodeSubject(companyId, companyUserId, List.of(UUID.randomUUID()));
    }
}
