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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ADR-023 §6 / IT-51 — a coincidência de tenant do dono é garantida <strong>em banco</strong>, por
 * FORE composta {@code (company_id, owner_company_user_id) → company_user(company_id, id)}.
 *
 * <p>Este teste fecha o 🟡-1 do {@code REVIEW-L0-022} §1.3, medido em PostgreSQL real:</p>
 *
 * <pre>
 *   company_user  M pertence a A
 *   folders       (company_id = B, owner_company_user_id = M)   →  ACEITO
 * </pre>
 *
 * <p>A FORE simples não cobre, e o índice único parcial <strong>também não</strong> — a chave dele
 * começa por {@code company_id}, logo ele serializa a unicidade dentro do tenant (INV-01) e nada
 * mais. Serializar não é impedir.</p>
 *
 * <p>Por que os TRÊS casos, e por que o terceiro é o que costuma faltar: a FORE composta é
 * verificada em <em>toda</em> escrita que produza o par inválido, e não só na inserção. O reviewer
 * mediu apenas {@code INSERT}. Uma pasta cross-tenant também nasce de um {@code UPDATE} de
 * {@code company_id} (pasta movida para outra empresa) ou de um {@code UPDATE} de
 * {@code owner_company_user_id} (dono trocado por uma membership alienígena) — e é o
 * {@code UPDATE} de dono que o próximo caminho de escrita de runtime (L3) de fato produz. Sem os
 * dois, a garantia está só pela metade.</p>
 *
 * <p>Por que IT e não UT: uma FOREIGN KEY é um objeto do banco. Um UT com mock mediria a checagem
 * em Java, que é exatamente o que não está em questão. A escrita é um {@code INSERT}/{@code UPDATE}
 * cru por {@link org.springframework.jdbc.core.JdbcTemplate} — nenhum serviço, nenhum repositório,
 * nenhum {@code catch} de aplicação que possa converter a violação em sucesso — e a asserção
 * exige o <strong>SQLSTATE</strong> {@code 23503} e o nome da constraint, não apenas "deu erro".</p>
 *
 * <p>Cada escrita roda na sua própria transação já commitada, para que nenhuma leitura interna da
 * aplicação pudesse enxergar a linha anterior e "detectar" o conflito por conta própria.</p>
 */
class FolderOwnerSameTenantIT extends AbstractIT {

    private static final String FK_NAME = "fk_folders_owner_same_tenant";
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private static final UUID OTHER_COMPANY = UUID.fromString("c0000000-0000-4000-8000-0000000000b1");
    private static final UUID OTHER_ROOT = UUID.fromString("c0000000-0000-4000-8000-0000000000b2");
    private static final UUID OTHER_APP_USER = UUID.fromString("c0000000-0000-4000-8000-0000000000b3");
    private static final UUID OTHER_MEMBERSHIP = UUID.fromString("c0000000-0000-4000-8000-0000000000b4");

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate inOwnTransaction;

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
        inOwnTransaction = new TransactionTemplate(transactionManager);
        seedForeignTenant();
    }

    /**
     * A second tenant, complete enough to host a folder: company, app_user, membership and the
     * physical root. The membership {@link #OTHER_MEMBERSHIP} is the alien owner — it belongs to
     * {@link #OTHER_COMPANY}, and that is precisely the pairing the constraint must reject.
     */
    private void seedForeignTenant() {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                OTHER_COMPANY, "Foreign Company", "Foreign Company", "90000000000099",
                "foreign-company", "foreign-company@example.invalid");
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                OTHER_APP_USER, "foreign-tenant-user@example.invalid", "Foreign Tenant User");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                OTHER_MEMBERSHIP, OTHER_COMPANY, OTHER_APP_USER);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                OTHER_ROOT, OTHER_COMPANY, "/" + OTHER_ROOT + "/");
    }

    @Test
    @DisplayName("whenFolderInsertedWithAlienOwner_thenCompositeForeignKeyRejectsWith23503")
    void whenFolderInsertedWithAlienOwner_thenCompositeForeignKeyRejectsWith23503() {
        // A pasta vive no tenant B (OTHER_COMPANY); o dono e a membership do tenant A
        // (FIXTURE_ADMIN_MEMBERSHIP). E exatamente a linha que o REVIEW-L0-022 mediu como ACEITA.
        assertThatThrownBy(() -> inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, ?, 'CUSTOM', 'Area pessoal alienigena', ?, 1, FALSE, ?)",
                UUID.randomUUID(), OTHER_COMPANY, OTHER_ROOT, "/" + OTHER_ROOT + "/alien/",
                FIXTURE_ADMIN_MEMBERSHIP)))
                .as("owner de outra empresa tem de falhar ALTO, na transacao, com 23503")
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOf(PSQLException.class)
                .satisfies(cause -> {
                    PSQLException psql = (PSQLException) cause;
                    assertThat(psql.getSQLState())
                            .as("23503 = foreign_key_violation")
                            .isEqualTo(FOREIGN_KEY_VIOLATION);
                    assertThat(psql.getMessage())
                            .as("a mensagem precisa nomear a constraint, para o operador ver a causa")
                            .contains(FK_NAME);
                });

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM folders WHERE name = 'Area pessoal alienigena'", Integer.class))
                .as("a escrita recusada nao pode ter deixado linha para tras")
                .isZero();
    }

    @Test
    @DisplayName("whenFolderCompanyIdUpdatedToAnotherTenant_thenCompositeForeignKeyRejectsWith23503")
    void whenFolderCompanyIdUpdatedToAnotherTenant_thenCompositeForeignKeyRejectsWith23503() {
        UUID folderId = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");

        assertThatThrownBy(() -> inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "UPDATE folders SET company_id = ? WHERE id = ?", OTHER_COMPANY, folderId)))
                .as("mudar so o company_id ja produz o par cross-tenant: a FORE composta cobre os dois campos")
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOf(PSQLException.class)
                .satisfies(cause -> {
                    PSQLException psql = (PSQLException) cause;
                    assertThat(psql.getSQLState()).isEqualTo(FOREIGN_KEY_VIOLATION);
                    assertThat(psql.getMessage()).contains(FK_NAME);
                });

        assertThat(jdbcTemplate.queryForObject(
                "SELECT company_id FROM folders WHERE id = ?", UUID.class, folderId))
                .as("a pasta nao pode ter migrado de empresa")
                .isEqualTo(FIXTURE_COMPANY);
    }

    @Test
    @DisplayName("whenFolderOwnerUpdatedToAlienMembership_thenCompositeForeignKeyRejectsWith23503")
    void whenFolderOwnerUpdatedToAlienMembership_thenCompositeForeignKeyRejectsWith23503() {
        UUID folderId = insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");

        assertThatThrownBy(() -> inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "UPDATE folders SET owner_company_user_id = ? WHERE id = ?", OTHER_MEMBERSHIP, folderId)))
                .as("trocar o dono por uma membership de outro tenant e o vetor do caminho de escrita de L3")
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOf(PSQLException.class)
                .satisfies(cause -> {
                    PSQLException psql = (PSQLException) cause;
                    assertThat(psql.getSQLState()).isEqualTo(FOREIGN_KEY_VIOLATION);
                    assertThat(psql.getMessage()).contains(FK_NAME);
                });

        assertThat(jdbcTemplate.queryForObject(
                "SELECT owner_company_user_id FROM folders WHERE id = ?", UUID.class, folderId))
                .as("o dono original tem de continuar dono")
                .isEqualTo(FIXTURE_ADMIN_MEMBERSHIP);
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
}
