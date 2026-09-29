package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyType;
import br.com.fusionlf.ecm.company.api.service.CompanyService;
import br.com.fusionlf.ecm.company.impl.ratelimit.CompanyCreateRateLimiter;
import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * ADR-023 §6 / IT-52 — o espelho positivo de IT-51: a FORE composta <strong>não pode</strong> derrubar
 * a árvore corporativa nem a provisão de raiz.
 *
 * <p>Este teste existe por causa do modo de falha R-16, e por causa da natureza de
 * {@code MATCH SIMPLE}. A FORE é composta e cobre {@code company_id}; a folga de que a árvore
 * corporativa precisa vem do fato de que a FORE é <strong>ignorada</strong> sempre que
 * {@code owner_company_user_id IS NULL} — que é o estado de toda pasta corporativa e da raiz. A
 * correção que fecha o furo cross-tenant é exatamente a que pode derrubar a criação de tenant
 * inteira, e a alternativa {@code MATCH FULL} a derrubaria de fato (obrigaria {@code company_id} a
 * ser NULL junto, numa coluna {@code NOT NULL}).</p>
 *
 * <p>Por isso a folga não é "garantida pela migration": é garantida <strong>por teste</strong>. É a
 * IT espelho de IT-46 pelo motivo exato de IT-46 existir.</p>
 *
 * <p>Os quatro casos: pasta corporativa na inserção, pasta corporativa no {@code UPDATE}, a raiz, e a
 * criação de tenant <strong>pela aplicação</strong> — o último é o que prova que
 * {@code TenantRootProvisioner} continua gravando uma raiz válida depois da mudança.</p>
 */
class FolderOwnerSameTenantPositiveIT extends AbstractIT {

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private CompanyService companyService;

    @Autowired
    private CompanyCreateRateLimiter companyCreateRateLimiter;

    private TransactionTemplate inOwnTransaction;

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
        companyCreateRateLimiter.clear();
        inOwnTransaction = new TransactionTemplate(transactionManager);
    }

    @Test
    @DisplayName("whenCorporateFolderInsertedWithNullOwner_thenItIsAccepted")
    void whenCorporateFolderInsertedWithNullOwner_thenItIsAccepted() {
        UUID folderId = UUID.randomUUID();

        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Corporativa', ?, 1, TRUE, NULL)",
                folderId, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + folderId + "/"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_company_user_id FROM folders WHERE id = ?", UUID.class, folderId))
                .as("MATCH SIMPLE: dono nulo tira a linha da validacao da FORE composta")
                .isNull();
    }

    @Test
    @DisplayName("whenCorporateFolderUpdatedToNullOwner_thenItIsAccepted")
    void whenCorporateFolderUpdatedToNullOwner_thenItIsAccepted() {
        UUID folderId = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");

        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "UPDATE folders SET owner_company_user_id = NULL WHERE id = ?", folderId));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_company_user_id FROM folders WHERE id = ?", UUID.class, folderId))
                .as("soltar o dono tambem tem de ser aceito — e nao e a migracao que vai decidir isso")
                .isNull();
    }

    @Test
    @DisplayName("whenRootInsertedWithoutOwner_thenItIsAccepted")
    void whenRootInsertedWithoutOwner_thenItIsAccepted() {
        UUID companyId = UUID.randomUUID();
        UUID rootId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, 'Root Tenant', 'Root Tenant', '90000000000077', 'root-tenant', "
                        + "'ACTIVE', 'LEGAL_ENTITY', 'root-tenant@example.invalid', '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId);

        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE, NULL)",
                rootId, companyId, "/" + rootId + "/"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT code FROM folders WHERE id = ?", String.class, rootId)).isEqualTo("ROOT");
    }

    @Test
    @DisplayName("whenTenantCreatedByApplication_thenRootIsProvisionedAndUsable")
    void whenTenantCreatedByApplication_thenRootIsProvisionedAndUsable() {
        Company created = companyService.create(company("52998224725", "Match Simple Tenant"));

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND code = 'ROOT'",
                Integer.class, created.getId()))
                .as("provisão de raiz (RF-03/INV-15) é o caminho que uma FORE composta errada derruba")
                .isOne();

        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_company_user_id FROM folders WHERE company_id = ? AND code = 'ROOT'",
                UUID.class, created.getId()))
                .as("a raiz nunca tem dono, logo nunca e validada pela FORE composta")
                .isNull();

        assertThatCode(() -> inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, (SELECT id FROM folders WHERE company_id = ? AND code = 'ROOT'), "
                        + "'CUSTOM', 'Corporativa do novo tenant', '/raiz/filha/', 1, TRUE, NULL)",
                UUID.randomUUID(), created.getId(), created.getId())))
                .as("a arvore corporativa do tenant recem-criado tem de continuar inseriVEL")
                .doesNotThrowAnyException();
    }

    private UUID insertPersonalArea(UUID companyId, UUID rootId, UUID ownerId, String name) {
        UUID folderId = UUID.randomUUID();
        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, FALSE, ?)",
                folderId, companyId, rootId, name, "/" + rootId + "/" + folderId + "/", ownerId));
        return folderId;
    }

    private Company company(String document, String name) {
        Company company = new Company();
        company.setLegalName(name);
        company.setTradeName(name);
        company.setDocument(Document.of(document));
        company.setType(CompanyType.LEGAL_ENTITY);
        company.setMainEmail(Email.of(name.toLowerCase().replace(' ', '-') + "@example.invalid"));
        company.setSlug(name.toLowerCase().replace(' ', '-'));
        return company;
    }
}
