package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * G-01 / IT-53 (ADR-023 §6) — detecção <strong>nombrada</strong> de dono de outra empresa.
 *
 * <p>Por que este gate existe <em>mesmo</em> com a FORE composta recém-adicionada: a constraint é a
 * <strong>mitigação</strong>, este gate é a <strong>detecção em base já violada</strong>. A
 * {@code fk_folders_owner_same_tenant} torna o item impossível por construção a partir de agora —
 * mas ela não reescreve o passado de uma base: um {@code restore} de dump anterior à decisão, ou uma
 * base migrada por um caminho que não passou pela migration, continua violada e silenciosa. É a
 * mesma separação que INV-19 já declara para o item {@code parent_id IS NULL}: constraint verifica
 * no instante da escrita, gate nomeia o ambiente degradado.</p>
 *
 * <p>E a assimetria de dano com {@code parent_id} (dívida 13, R-2) é o que torna a assimetria
 * <em>de tratamento</em> necessária e não opcional: o pai alienígena se denuncia na árvore; o dono
 * alienígena produz um <strong>nó morto</strong> — invisível para o tenant que o contém, porque não
 * compartilha, não herda e tem um único {@code MANAGE} cujo sujeito pertence a outra empresa. Um
 * nó morto precisa de alguém que o procure.</p>
 *
 * <p>Escopo desta classe: <strong>somente IT-53</strong>. As demais checagens de G-01 (IT-42 estado
 * da área pessoal, IT-49 pai alienígena, IT-50 exclusividade de pai nulo) são do lote L7 e não são
 * implementadas aqui — este arquivo existe para que a detecção do dono cross-tenant não fique
 * órfã enquanto o resto do gate não chega. Ele é IT e não parte do gate estático porque a garantia
 * é de <em>dado</em>, e dado só se observa contra um PostgreSQL migrado de verdade.</p>
 *
 * <p>A contagem é exata e o dump é limitado ({@link #OFFENDER_LIMIT}), para que uma base realmente
 * quebrada não inunde o log de CI — o mesmo contrato de
 * {@code TenantRootProvisioningGateIT}.</p>
 */
class PersonalFolderGateIT extends AbstractIT {

    private static final int OFFENDER_LIMIT = 50;

    private static final String GATE_QUERY = """
            SELECT c.slug, f.id AS folder_id, cu.id AS company_user_id, owner_c.slug AS owner_tenant_slug
            FROM folders f
            JOIN company c ON c.id = f.company_id
            JOIN company_user cu ON cu.id = f.owner_company_user_id
            JOIN company owner_c ON owner_c.id = cu.company_id
            WHERE cu.company_id <> f.company_id
            ORDER BY c.slug, f.id
            LIMIT ?
            """;

    private static final String GATE_COUNT_QUERY = """
            SELECT COUNT(*)
            FROM folders f
            JOIN company_user cu ON cu.id = f.owner_company_user_id
            WHERE cu.company_id <> f.company_id
            """;

    /**
     * The mitigation as PostgreSQL itself describes it, so that {@link #withOwnerForeignKeyRemoved}
     * can put back exactly what it took out instead of a hand-written copy of the DDL.
     * {@code DISTINCT ON} keeps a single rendering if several indexes ever back the same constraint.
     */
    private static final String OWNER_FOREIGN_KEY_QUERY = """
            SELECT DISTINCT ON (c.conname) c.conname, pg_get_constraintdef(c.oid) AS definition
              FROM pg_constraint c
             WHERE c.conrelid = 'folders'::regclass
               AND c.contype = 'f'
               AND c.confrelid = 'company_user'::regclass
               AND c.conname = 'fk_folders_owner_same_tenant'
             ORDER BY c.conname
            """;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate inOwnTransaction;

    @BeforeEach
    void seed() {
        resetDatabase();
        seedAclFixtureRows();
        inOwnTransaction = new TransactionTemplate(transactionManager);
    }

    @Test
    @DisplayName("IT-53.1: whenNoAlienOwnerExists_thenGatePasses")
    void whenNoAlienOwnerExists_thenGatePasses() {
        insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_ADMIN_MEMBERSHIP, "Admin");
        insertPersonalArea(FIXTURE_COMPANY, FIXTURE_ROOT, FIXTURE_MEMBER_MEMBERSHIP, "Membro");

        assertThat(alienOwners()).isEmpty();
        assertThat(totalAlienOwners()).isZero();
        assertThatCode(this::assertNoAlienOwner).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("IT-53.2: whenAlienOwnerExists_thenGateFailsNamingTenantAndMembership")
    void whenAlienOwnerExists_thenGateFailsNamingTenantAndMembership() {
        UUID foreignCompany = insertForeignTenant("alien-owner-tenant", "Alien Owner Tenant", "70000000000001");
        UUID foreignMembership = insertMembership(foreignCompany, "alien-owner-user");
        UUID folderId = UUID.randomUUID();

        // Escrita por JDBC cru, com a mitigacao desligada: e assim que uma base violada se
        // apresenta (restore de dump, convergencia antiga). E o que o gate existe para enxergar.
        withOwnerForeignKeyRemoved(() -> {
            inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                    "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                            + "inherit_permissions, owner_company_user_id) "
                            + "VALUES (?, ?, ?, 'CUSTOM', 'Area morta', ?, 1, FALSE, ?)",
                    folderId, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + folderId + "/",
                    foreignMembership));

            List<String> offenders = alienOwners();
            assertThat(offenders).hasSize(1);
            assertThat(offenders.get(0))
                    .as("a mensagem precisa nomear o slug do tenant que CONTEM a pasta, a pasta e a "
                            + "membership dona")
                    .contains("acl-fixture-company")
                    .contains(folderId.toString())
                    .contains(foreignMembership.toString())
                    .contains("alien-owner-tenant");

            assertThatThrownBy(this::assertNoAlienOwner)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("FOLDER_OWNER_CROSS_TENANT")
                    .hasMessageContaining(foreignMembership.toString());
        });
    }

    @Test
    @DisplayName("IT-53.3: whenOffendersExceedTheLimit_thenCountIsExactAndDumpIsBounded")
    void whenOffendersExceedTheLimit_thenCountIsExactAndDumpIsBounded() {
        UUID foreignCompany = insertForeignTenant("bulk-alien-tenant", "Bulk Alien Tenant", "70000000000002");

        withOwnerForeignKeyRemoved(() -> {
            for (int i = 0; i < OFFENDER_LIMIT + 7; i++) {
                UUID membership = insertMembership(foreignCompany, "bulk-alien-user-" + i);
                final UUID folderId = UUID.randomUUID();
                final String folderName = "Bulk " + i;
                inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                        "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                                + "inherit_permissions, owner_company_user_id) "
                                + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, FALSE, ?)",
                        folderId, FIXTURE_COMPANY, FIXTURE_ROOT, "/" + FIXTURE_ROOT + "/" + folderId + "/",
                        folderName, membership));
            }

            List<String> dump = alienOwners();

            assertThat(totalAlienOwners())
                    .as("a contagem tem de ser exata, mesmo com o dump truncado")
                    .isEqualTo(OFFENDER_LIMIT + 7L);
            assertThat(dump).hasSize(OFFENDER_LIMIT);
        });
    }

    private void assertNoAlienOwner() {
        long total = totalAlienOwners();
        if (total == 0) {
            return;
        }
        List<String> sample = alienOwners();
        throw new IllegalStateException(
                "FOLDER_OWNER_CROSS_TENANT: " + total + " folders row(s) whose owner_company_user_id "
                        + "belongs to another company -> "
                        + (total > sample.size() ? "first " + sample.size() + " of " + total + ": " : "")
                        + sample);
    }

    private List<String> alienOwners() {
        return jdbcTemplate.query(GATE_QUERY, (rs, rowNum) ->
                rs.getString("slug") + " -> folder " + rs.getObject("folder_id")
                        + " owned by company_user " + rs.getObject("company_user_id")
                        + " (tenant " + rs.getString("owner_tenant_slug") + ")",
                OFFENDER_LIMIT);
    }

    private long totalAlienOwners() {
        Long count = jdbcTemplate.queryForObject(GATE_COUNT_QUERY, Long.class);
        return count == null ? 0L : count;
    }

    /**
     * Drops the composite FK, runs {@code body}, then purges the violating rows and restores the FK
     * <strong>exactly as the catalogue described it</strong>.
     *
     * <p>This is how a real violation is manufactured: the constraint makes it impossible from now
     * on, so the gate can only be exercised by temporarily removing the mitigation. Restoring it
     * requires purging first — {@code ADD CONSTRAINT} re-validates every existing row, so leaving
     * the dead nodes behind would fail the restore. Purging is not a concession: a cross-tenant
     * owner is a dead node by definition (ADR-023 §4.1), there is nothing to salvage, and
     * {@code @BeforeEach} truncates anyway.</p>
     *
     * <p><strong>Why the definition is read back from {@code pg_constraint} instead of being typed
     * here</strong> (revisão 🟡-4 de {@code REVIEW-ADR-023-022}). A hand-written {@code ADD
     * CONSTRAINT ...} in this {@code finally} is the <em>third</em> copy of the constraint
     * definition — the migration is the first, the named rollback in {@code DELTA-SPEC §11} and in
     * the migration header is the second — and nothing compared the three. The consequence of a
     * divergence is silent and it inverts the meaning of the gate: if the migration changed the
     * definition (say, to {@code ON DELETE CASCADE}) and this string did not, the gate would restore
     * the <em>old</em> definition and then cheerfully test a schema that production never has, green.
     * Reading {@code pg_get_constraintdef} makes the migration the single source: whatever it says is
     * what the gate removes and puts back, and the post-restore comparison below proves the restore
     * was faithful. Editing the migration now changes what this gate tests, with no edit here.</p>
     *
     * <p>The constraint is verified present on entry and byte-identical on exit, so this class can
     * neither run without the mitigation nor leave the schema weaker than it found it — the other
     * gate cases depend on the FK being there.</p>
     */
    private void withOwnerForeignKeyRemoved(Runnable body) {
        OwnerForeignKey original = ownerForeignKey();
        assertThat(original)
                .as("a mitigacao precisa estar no lugar para o gate poder desliga-la")
                .isNotNull();
        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.execute(
                "ALTER TABLE folders DROP CONSTRAINT " + original.name()));
        try {
            body.run();
        } finally {
            inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.execute(
                    "DELETE FROM folders f USING company_user cu "
                            + "WHERE cu.id = f.owner_company_user_id AND cu.company_id <> f.company_id"));
            inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.execute(
                    "ALTER TABLE folders ADD CONSTRAINT " + original.name() + " " + original.definition()));
            assertThat(ownerForeignKey())
                    .as("a mitigacao tem de voltar intacta: este gate nao pode enfraquecer o schema, "
                            + "e o DDL restaurado tem de ser o da migration — nao uma copia "
                            + "desatualizada que faria o gate testar um schema diferente do de produção")
                    .isEqualTo(original);
        }
    }

    /**
     * The composite owner FK as PostgreSQL itself describes it, or {@code null} when it is absent.
     *
     * <p>Note that {@code pg_get_constraintdef} omits {@code NOT DEFERRABLE} because it is the
     * default; restoring from the catalogue output therefore reproduces the same non-deferrable
     * constraint, and the {@code isEqualTo(original)} comparison above is an exact match on the
     * catalogue's own rendering — which is the only comparison that cannot drift from what the
     * database actually holds.</p>
     */
    private OwnerForeignKey ownerForeignKey() {
        List<OwnerForeignKey> found = jdbcTemplate.query(OWNER_FOREIGN_KEY_QUERY,
                (rs, rowNum) -> new OwnerForeignKey(rs.getString("conname"), rs.getString("definition")));
        return found.isEmpty() ? null : found.get(0);
    }

    private record OwnerForeignKey(String name, String definition) {
    }

    private UUID insertForeignTenant(String slug, String legalName, String document) {
        UUID companyId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                companyId, legalName, legalName, document, slug, slug + "@example.invalid");
        return companyId;
    }

    private UUID insertMembership(UUID companyId, String emailLocalPart) {
        UUID appUserId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, status) VALUES (?, ?, ?, 'ACTIVE')",
                appUserId, emailLocalPart + "@example.invalid", emailLocalPart);
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                membershipId, companyId, appUserId);
        return membershipId;
    }

    private void insertPersonalArea(UUID companyId, UUID rootId, UUID ownerId, String name) {
        UUID folderId = UUID.randomUUID();
        inOwnTransaction.executeWithoutResult(status -> jdbcTemplate.update(
                "INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions, owner_company_user_id) "
                        + "VALUES (?, ?, ?, 'CUSTOM', ?, ?, 1, FALSE, ?)",
                folderId, companyId, rootId, name, "/" + rootId + "/" + folderId + "/", ownerId));
    }
}
