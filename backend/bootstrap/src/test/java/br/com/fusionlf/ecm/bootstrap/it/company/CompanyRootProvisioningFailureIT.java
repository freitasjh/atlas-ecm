package br.com.fusionlf.ecm.bootstrap.it.company;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.api.service.TenantRootProvisioner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * BE-04 (bug {@code acl-seed-tenant-no-root}) — transactional atomicity: when the root
 * provisioning fails in the middle of tenant creation, <strong>nothing</strong> is persisted
 * (no orphan company, no orphan root, no grant).
 *
 * <p>Separate class on purpose: it replaces the {@link TenantRootProvisioner} bean, so it
 * needs its own application context. A spy cannot be used here: stubbing a spy invokes the
 * real method, and the real provisioning of an arbitrary (matcher) id would run against
 * the container before the stub takes effect.</p>
 *
 * <p><b>Known gap (registered, accepted for this round).</b> {@code @MockitoBean} replaces the
 * <em>port</em>, so this class proves the <b>transactional boundary</b> — the creation rolls back
 * when provisioning throws — but it does <b>not</b> prove that a real failure inside
 * {@code RootFolderWriter} (constraint violation, dead connection) rolls the company back. The
 * real write path is covered elsewhere: {@code TenantAdminRootGrantListenerTest} (producer-side
 * rollback semantics) and {@code CompanyRootProvisioningIT} TC-06/TC-07 (real
 * {@code RootFolderWriter} writes). Closing this gap properly means a container-level fault
 * injection (e.g. a violated CHECK on the second statement), which is its own batch.</p>
 *
 * <p><b>On the two cases being close relatives</b> (documented instead of merged, so no test is
 * lost): TC-01 asserts the <b>absence of every side effect</b> (company, folders, node_grant all
 * empty) for a tenant created through the rate-limited happy input; TC-02 asserts the
 * <b>propagation of the cause</b> (the exception message reaches the caller) and re-checks the
 * invariant through the gate's own question ({@code rootlessTenants()} is empty), which is the
 * shape CI would read. Merging them would lose one of the two questions.</p>
 */

class CompanyRootProvisioningFailureIT extends AbstractIT {

    @Autowired
    private CompanyService companyService;

    @MockitoBean
    private TenantRootProvisioner rootProvisioner;

    @BeforeEach
    void resetState() {
        resetDatabase();
    }

    @Test
    @DisplayName("TC-01: whenRootProvisioningFails_thenNoCompanyIsPersisted")
    void whenRootProvisioningFails_thenNoCompanyIsPersisted() {
        when(rootProvisioner.provisionRoot(any()))
                .thenThrow(new DomainException("root provisioning failure"));

        assertThatThrownBy(() -> companyService.create(company("52998224725", "Root Rollback")))
                .isInstanceOf(BaseException.class);

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company WHERE document = ?", Integer.class, "52998224725")).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM folders", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM node_grant", Integer.class)).isZero();
    }

    @Test
    @DisplayName("TC-02: whenRootProvisioningFails_thenCreationFailsAndLeavesNoHalfProvisionedTenant")
    void whenRootProvisioningFails_thenCreationFailsAndLeavesNoHalfProvisionedTenant() {
        when(rootProvisioner.provisionRoot(any()))
                .thenThrow(new DomainException("root provisioning failure"));

        Company doomed = company("11144477735", "Never Born");

        assertThatThrownBy(() -> companyService.create(doomed))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("provisioning failure");

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company WHERE document = ?", Integer.class, "11144477735")).isZero();
        assertThat(rootlessTenants()).isEmpty();
    }

    private List<String> rootlessTenants() {
        return jdbcTemplate.queryForList(
                "SELECT slug FROM company c WHERE NOT EXISTS "
                        + "(SELECT 1 FROM folders f WHERE f.company_id = c.id AND f.code = 'ROOT')",
                String.class);
    }

    private Company company(String document, String name) {
        Company company = new Company();
        company.setLegalName(name);
        company.setTradeName(name);
        company.setDocument(Document.of(document));
        company.setSlug(name.toLowerCase().replace(' ', '-'));
        company.setType(CompanyType.LEGAL_ENTITY);
        company.setMainEmail(Email.of(name.toLowerCase().replace(' ', '-') + "@example.invalid"));
        return company;
    }
}
