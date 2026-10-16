package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.identity.api.events.TenantAdminAssigned;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.IllegalTransactionStateException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Bug {@code acl-seed-tenant-no-root}, round 3 — the transaction precondition of the
 * {@code TenantAdminAssigned} consumer.
 *
 * <p>The consumer is the missing step that gives a tenant a usable root ACL, and its
 * {@code processed_event} mark and its effect must commit <b>in the producer's transaction</b>. If
 * the listener could start a transaction of its own ({@code Propagation.REQUIRED}), a future
 * publisher outside a transaction would commit the mark and the grant while the membership itself
 * never committed — split-brain, and worse, the mark would say "processed" for a membership that
 * does not exist, so a later, correct delivery would be silently skipped and the Drive would stay
 * 503 forever.</p>
 *
 * <p>That is the only safety precondition of the design, so it is
 * {@link org.springframework.transaction.annotation.Propagation#MANDATORY}: fail loud and early
 * instead of quietly opening the window. Every current producer ({@code createDirect},
 * {@code createDirectMember}, {@code accept}, {@code update}) is itself transactional, so the
 * production paths are unaffected — which is the other half of what this class proves, together
 * with {@code CompanyRootProvisioningIT}.</p>
 */
class TenantAdminRootGrantTransactionIT extends AbstractIT {

    @Autowired
    private ApplicationEventPublisher publisher;

    @Autowired
    private CompanyService companyService;

    private UUID companyId;

    @BeforeEach
    void resetState() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
        Company company = new Company();
        company.setLegalName("No Transaction Tenant");
        company.setTradeName("No Transaction Tenant");
        company.setDocument(Document.of("52998224725"));
        company.setType(CompanyType.LEGAL_ENTITY);
        company.setSlug("no-transaction-tenant");
        company.setMainEmail(Email.of("no-transaction-tenant@example.invalid"));
        companyId = companyService.create(company).getId();
    }

    @Test
    @DisplayName("TC-16: whenTenantAdminAssignedIsPublishedOutsideATransaction_thenItFailsAndNothingIsRecorded")
    void whenTenantAdminAssignedIsPublishedOutsideATransaction_thenItFailsAndNothingIsRecorded() {
        // the test method itself is not transactional, so this publish has no producer transaction
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM folders WHERE company_id = ?",
                Integer.class, companyId)).isOne();
        // ADR-024: the provisioner writes the node-local EVERYONE WRITE baseline, so the assertion
        // targets the identifiable grants: publishing outside a transaction must record none.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = FALSE",
                Integer.class, companyId)).isZero();

        Throwable thrown = catchThrowable(() -> publisher.publishEvent(
                new TenantAdminAssigned(companyId, UUID.randomUUID(), null)));

        assertThat(thrown).isNotNull();
        assertThat(causeChainOf(thrown)).contains(IllegalTransactionStateException.class);
        // the mark is not written and no grant is created for a membership that does not exist
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap'",
                Integer.class)).isZero();
        // ADR-024: the provisioner writes the node-local EVERYONE WRITE baseline, so the assertion
        // targets the identifiable grants: publishing outside a transaction must record none.
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = FALSE",
                Integer.class, companyId)).isZero();
    }

    private java.util.List<Class<?>> causeChainOf(Throwable thrown) {
        java.util.List<Class<?>> chain = new java.util.ArrayList<>();
        Throwable current = thrown;
        while (current != null && chain.size() < 10) {
            chain.add(current.getClass());
            current = current.getCause();
        }
        return chain;
    }
}
