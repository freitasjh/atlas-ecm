package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * UT-L0-02 (feature 022, lote L0) — INV-01 garantida por <strong>banco</strong>, não por transação.
 *
 * <p>Prova o que o ADR §3.2.2 exige: a unicidade da área pessoal por tenant é imposta pelo índice
 * único parcial {@code uq_folders_personal_owner} sobre
 * {@code UNIQUE (company_id, owner_company_user_id) WHERE owner_company_user_id IS NOT NULL}.</p>
 *
 * <p>Por que isto roda como IT e não como UT: um índice único é um objeto do banco. Um UT com
 * mock de repository mediria a checagem em Java, que é exatamente o que o ADR §3.2.2 rejeita
 * (unicidade só por transação não serializa concorrência). O teste é escrito para que a causa da
 * falha seja o índice e nada mais:</p>
 * <ul>
 *   <li>a escrita é um {@code INSERT} cru por {@link org.springframework.jdbc.core.JdbcTemplate} —
 *       nenhum serviço, nenhum repositório, nenhuma checagem {@code SELECT}-then-{@code INSERT};</li>
 *   <li>cada inserção roda na <strong>su própria transação já commitada</strong>, de modo que
 *       qualquer leitura interna da aplicação seria incapaz de enxergar a linha anterior;</li>
 *   <li>a asserção exige SQLSTATE {@code 23505} ({@code unique_violation}) e o nome do índice na
 *       mensagem — não basta "deu erro".</li>
 * </ul>
 *
 * <p>Este é o {@code UT-L0-02} da matriz de TASKS; ele é registrado como IT porque a regra do
 * projeto proíbe H2 e exige PostgreSQL real para prova de schema×constraint.</p>
 */
class FolderOwnerUniquenessIT extends AbstractIT {

    private static final String INDEX_NAME = "uq_folders_personal_owner";
    private static final String UNIQUE_VIOLATION = "23505";

    private static final UUID SECOND_COMPANY = UUID.fromString("b0000000-0000-4000-8000-0000000000a1");
    private static final UUID SECOND_ROOT = UUID.fromString("b0000000-0000-4000-8000-0000000000a2");
    private static final UUID SECOND_TENANT_USER = UUID.fromString("b0000000-0000-4000-8000-0000000000a3");
    private static final UUID SECOND_TENANT_APP_USER = UUID.fromString("b0000000-0000-4000-8000-0000000000a4");

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate inOwnTransaction;

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
        inOwnTransaction = new TransactionTemplate(transactionManager);
        seedSecondTenant();
    }

    private void seedSecondTenant() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                SECOND_COMPANY, "Second Company", "Second Company", "90000000000002",
                "second-company", "second-company@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                SECOND_TENANT_APP_USER, "second-tenant-user@example.invalid", "Second Tenant User");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                SECOND_TENANT_USER, SECOND_COMPANY, SECOND_TENANT_APP_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                SECOND_ROOT, SECOND_COMPANY, "/" + SECOND_ROOT + "/");
    }

    /**
     * Commits each personal-area row in its own transaction. No read of {@code folders} happens
     * between the two, so the only thing that can reject the second one is the unique index.
     */
    private UUID insertPersonalArea(UUID companyId, UUID rootId, UUID ownerId, String name) {
        UUID folderId = UUID.randomUUID();
        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, FALSE, ?)",
                folderId, companyId, rootId, name, "/" + rootId + "/" + folderId + "/", ownerId));
        return folderId;
    }

    @Test
    @DisplayName("whenTwoDistinctOwnersInSameTenant_thenBothPersonalAreasExist")
    void whenTwoDistinctOwnersInSameTenant_thenBothPersonalAreasExist() {
        UUID first = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");
        UUID second = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP, "Membro");

        assertThat(jdbcTemplate.queryForList(
                "SELECT id FROM folders WHERE company_id = ? AND owner_company_user_id IS NOT NULL ORDER BY id",
                UUID.class, FIXTURE_COMPANY))
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    @DisplayName("whenSameOwnerTwiceInSameTenant_thenUniqueIndexRejectsSecondRow")
    void whenSameOwnerTwiceInSameTenant_thenUniqueIndexRejectsSecondRow() {
        insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");

        assertThatThrownBy(() -> insertPersonalArea(
                FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin copia"))
                .as("a recusa tem que vir do indice unico parcial, nao de uma checagem em Java")
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOf(PSQLException.class)
                .satisfies(cause -> {
                    PSQLException psql = (PSQLException) cause;
                    assertThat(psql.getSQLState()).isEqualTo(UNIQUE_VIOLATION);
                    assertThat(psql.getMessage()).contains(INDEX_NAME);
                });

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE company_id = ? AND owner_company_user_id = ?",
                Integer.class, FIXTURE_COMPANY, FIXTURE_ADMIN_MEMBERSHIP))
                .as("a segunda escrita nao pode ter entrado parcialmente")
                .isOne();
    }

    /**
     * The index key is <strong>per tenant</strong>: {@code (company_id, owner_company_user_id)}, not
     * {@code (owner_company_user_id)}.
     *
     * <p>Named honestly on purpose. "Same owner in two tenants" is <em>not</em> representable in this
     * model — a {@code company_user} belongs to exactly one {@code company} — so a test claiming to
     * prove that would be proving something else. What this test actually pins is the shape of the
     * key, read from the catalog, plus the fact that personal areas in two different tenants coexist
     * without tripping the index.</p>
     */    @Test
    @DisplayName("whenPersonalAreasExistInTwoTenants_thenIndexIsKeyedPerTenantAndBothAreAccepted")
    void whenPersonalAreasExistInTwoTenants_thenIndexIsKeyedPerTenantAndBothAreAccepted() {
        String indexDefinition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE indexname = ?", String.class, INDEX_NAME);

        assertThat(indexDefinition)
                .as("a chave precisa comecar por company_id, ou a unicidade vazaria entre tenants")
                .containsPattern("(?i)UNIQUE INDEX \\S+ ON public\\.folders USING btree \\(company_id, owner_company_user_id\\)")
                .containsPattern("(?i)WHERE \\(owner_company_user_id IS NOT NULL\\)");

        UUID membershipInFirstTenant = FIXTURE_ADMIN_MEMBERSHIP;
        UUID membershipInSecondTenant = UUID.randomUUID();
        UUID thirdAppUser = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                thirdAppUser, "third-company-user@example.invalid", "Third Company User");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                membershipInSecondTenant, SECOND_COMPANY, thirdAppUser);

        UUID first = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, membershipInFirstTenant, "Admin");
        UUID second = insertPersonalArea(SECOND_COMPANY, SECOND_ROOT, membershipInSecondTenant, "Outro tenant");

        assertThat(first).isNotEqualTo(second);
        assertThat(jdbcTemplate.queryForList(
                "SELECT id FROM folders WHERE owner_company_user_id IS NOT NULL ORDER BY id",
                UUID.class))
                .as("uma area pessoal por tenant, para dois tenants distintos")
                .containsExactlyInAnyOrder(first, second);
    }

    @Test
    @DisplayName("whenOwnerIsNull_thenPartialIndexDoesNotConstrainCorporateFolders")
    void whenOwnerIsNull_thenPartialIndexDoesNotConstrainCorporateFolders() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Corporativa A', ?, 1, TRUE)",
                first, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + first + "/"));
        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, inherit_permissions) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Corporativa B', ?, 1, TRUE)",
                second, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + second + "/"));

        // O indice e PARCIAL: pastas corporativas com dono nulo nao se restringem entre si, e as tres
        // coexistem (a do fixture mais as duas inseridas aqui).
        List<UUID> corporateChildren = jdbcTemplate.queryForList(
                "SELECT id FROM folders WHERE owner_company_user_id IS NULL AND depth = 1",
                UUID.class);
        assertThat(corporateChildren).hasSize(3).contains(first, second, FIXTURE_FOLDER);
    }

    @Test
    @DisplayName("whenPersonalAreaOwnerIsDeleted_thenRestrictRejectsTheMembershipDeletion")
    void whenPersonalAreaOwnerIsDeleted_thenRestrictRejectsTheMembershipDeletion() {
        insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP, "Membro");

        assertThatThrownBy(() -> inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "DELETE FROM company_user WHERE id = ?", FIXTURE_MEMBER_MEMBERSHIP)))
                .as("ON DELETE RESTRICT: apagamento de membership dono falha alto em vez de orfa a area pessoal")
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOf(PSQLException.class)
                .satisfies(cause -> {
                    PSQLException psql = (PSQLException) cause;
                    assertThat(psql.getSQLState())
                            .as("23503 = foreign_key_violation")
                            .isEqualTo("23503");
                    assertThat(psql.getMessage())
                            .as("a mensagem precisa nomear a FK do dono, para que o operator veja a causa. "
                                    + "ADR-023 trocou a FORE simples pela composta fk_folders_owner_same_tenant, "
                                    + "entao o nome da constraint — e nao mais a coluna — e o que nomeia a causa; "
                                    + "a coluna isolada nao aparece mais na mensagem porque a chave e o par")
                            .contains("fk_folders_owner_same_tenant")
                            .contains("folders");
                });

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE owner_company_user_id = ?",
                Integer.class, FIXTURE_MEMBER_MEMBERSHIP))
                .as("a area pessoal sobrevive a tentativa de apagar o dono (RF-10 / INV-12)")
                .isOne();
    }
}
