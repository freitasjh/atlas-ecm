package br.com.fusionlf.ecm.bootstrap.it.document;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IT-54 (ADR-023 §3.2, revisão 🟡-1 de {@code REVIEW-ADR-023-022}) — a FORE do dono é
 * <strong>uma</strong>, e é a <strong>composta</strong>.
 *
 * <p>Por que esta classe existe. A migration {@code V20260928001} remove a FORE simples com
 * {@code DROP CONSTRAINT IF EXISTS folders_owner_company_user_id_fkey} e depois adiciona a composta.
 * Se o nome real que o Postgres gerou divergir desse nome — o {@code IF EXISTS} emite {@code NOTICE},
 * o {@code DROP} vira no-op e a execução <strong>segue</strong> — a FORE simples sobrevive ao lado da
 * composta, e nada na suíte percebia: o gate de contagem contava {@code conname =
 * 'fk_folders_owner_same_tenant'} e a IT semântica provava que a composta rejeita. Duas fontes para
 * a mesma garantia, que é exatamente o que o ADR-023 §3.2 rejeita ("uma fonte, um nome").</p>
 *
 * <p>Por que é estrutural e não textual. O pin G-05 ({@code SchemaAlignmentTest}) é substring sobre
 * o texto das migrations, roda sem Docker e <strong>não substitui</strong> esta classe: ele lê o que
 * foi <em>escrito</em>, esta lê o que o PostgreSQL <em>entendeu</em>. A mutação que mata esta classe
 * é reintroduzir {@code REFERENCES company_user(id)} na coluna com qualquer nome — e ela morre aqui
 * antes de qualquer substring poder mascará-la.</p>
 *
 * <p>Por que "exatamente 1" e não "a simples não existe com este nome". Contar por nome é o mesmo
 * erro do {@code DROP IF EXISTS}: ele só enxerga o nome que alguém adivinhou. Aqui a contagem é por
 * <strong>alvo</strong> ({@code confrelid = company_user}), que é a propriedade estrutural que
 * importa, e o nome é conferido em seguida, sobre a única constraint que sobrou.</p>
 *
 * <p>Sem seed e sem escrita: esta classe só lê o catálogo de um banco migrado de verdade, e não pode
 * perturbar o schema que as demais ITs do gate usam.</p>
 */
class FolderOwnerForeignKeyCatalogIT extends AbstractIT {

    /**
     * Toda FORE de {@code folders} cujo alvo é {@code company_user}, com as colunas dos dois lados
     * resolvidas a partir de {@code pg_constraint} ({@code conkey}/{@code confkey}) contra
     * {@code pg_attribute}. Não há string de nome no filtro — o filtro é a <em>relação alvo</em>.
     */
    private static final String OWNER_FOREIGN_KEYS_QUERY = """
            SELECT c.conname,
                   (SELECT string_agg(a.attname, ',' ORDER BY k.ord)
                      FROM unnest(c.conkey) WITH ORDINALITY AS k(attnum, ord)
                      JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.attnum) AS child_columns,
                   (SELECT string_agg(a.attname, ',' ORDER BY k.ord)
                      FROM unnest(c.confkey) WITH ORDINALITY AS k(attnum, ord)
                      JOIN pg_attribute a ON a.attrelid = c.confrelid AND a.attnum = k.attnum) AS parent_columns
              FROM pg_constraint c
             WHERE c.conrelid = 'folders'::regclass
               AND c.contype = 'f'
               AND c.confrelid = 'company_user'::regclass
             ORDER BY c.conname
            """;

    /**
     * O nome que a migration descarta no passo 2. Fixado aqui para que uma renomeação do {@code DROP}
     * — ou do nome que o Postgres gera — apareça como falha nomeada, e não como {@code NOTICE} no log
     * de uma migration que todo mundo lê como se tivesse funcionado.
     */
    private static final String SIMPLE_OWNER_FOREIGN_KEY = "folders_owner_company_user_id_fkey";

    private static final String COMPOSITE_OWNER_FOREIGN_KEY = "fk_folders_owner_same_tenant";

    @Test
    @DisplayName("IT-54.1: whenOwnerForeignKeysAreInspected_thenExactlyOneTargetsCompanyUserAndItIsTheCompositeOne")
    void whenOwnerForeignKeysAreInspected_thenExactlyOneTargetsCompanyUserAndItIsTheCompositeOne() {
        List<OwnerForeignKey> foreignKeys = ownerForeignKeys();

        assertThat(foreignKeys)
                .as("ADR-023 §3.2 (uma fonte, um nome): a coluna nasce plain e a FORE entra nomeada, "
                        + "entao TEM de existir exatamente uma FORE de folders -> company_user. Duas "
                        + "significam que a simples sobreviveu ao DROP IF EXISTS e ninguem viu")
                .hasSize(1);

        OwnerForeignKey only = foreignKeys.get(0);
        assertThat(only.name())
                .as("a unica FORE folders -> company_user tem de ser a composta nomeada; se o nome "
                        + "divergir, a constraint que sobrou e a que o ADR-023 nomeou nao sao a mesma")
                .isEqualTo(COMPOSITE_OWNER_FOREIGN_KEY);
        assertThat(only.childColumns())
                .as("a composta cobre company_id; a simples so cobria owner_company_user_id e por isso "
                        + "provava que a linha existe, nao que e do mesmo tenant")
                .containsExactly("company_id", "owner_company_user_id");
        assertThat(only.parentColumns())
                .as("o alvo composto (company_id, id) so e referenciavel porque a habilitadora "
                        + "UNIQUE (company_id, id) existe em company_user — a constraint tautologica "
                        + "do ADR-023 §3.1")
                .containsExactly("company_id", "id");
    }

    @Test
    @DisplayName("IT-54.2: whenTheSimpleOwnerForeignKeyIsLookedUpByName_thenItIsAbsentFromTheCatalog")
    void whenTheSimpleOwnerForeignKeyIsLookedUpByName_thenItIsAbsentFromTheCatalog() {
        Integer simpleSurvivors = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM pg_constraint WHERE conrelid = 'folders'::regclass "
                        + "AND conname = ?", Integer.class, SIMPLE_OWNER_FOREIGN_KEY);

        assertThat(simpleSurvivors)
                .as("ADR-023 §3.2: o passo 2 da migration descarta a FORE simples pelo nome '%s'. Se "
                        + "ela ainda esta aqui, o nome que a migration descarta divergiu do que o "
                        + "Postgres gerou e o DROP IF EXISTS foi no-op silencioso — a garantia continua "
                        + "de pe (a composta e adicionada de qualquer forma), mas ha entulho de schema "
                        + "invisivel. Se este teste falhar, a linha do DROP na migration e a constante "
                        + "deste teste precisam do mesmo nome",
                        SIMPLE_OWNER_FOREIGN_KEY)
                .isZero();
    }

    private List<OwnerForeignKey> ownerForeignKeys() {
        return jdbcTemplate.query(OWNER_FOREIGN_KEYS_QUERY, (rs, rowNum) -> new OwnerForeignKey(
                rs.getString("conname"),
                splitColumns(rs.getString("child_columns")),
                splitColumns(rs.getString("parent_columns"))));
    }

    private static List<String> splitColumns(String joined) {
        return joined == null ? List.of() : Arrays.asList(joined.split(","));
    }

    private record OwnerForeignKey(String name, List<String> childColumns, List<String> parentColumns) {
    }
}
