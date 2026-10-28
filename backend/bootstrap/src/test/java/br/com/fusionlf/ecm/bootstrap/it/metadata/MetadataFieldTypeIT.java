package br.com.fusionlf.ecm.bootstrap.it.metadata;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.metadata.impl.entity.MetadataDefinitionEntity;
import br.com.fusionlf.ecm.metadata.impl.repository.MetadataDefinitionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bloco de ordem e de referencia de lookup do {@code MetadataDefinitionRepository} (BE-13).
 *
 * <p>Por que IT e nao unit: repositorio nao tem unitario neste repo (regra da casa, SPEC §11);
 * a ordem de {@code findByType} so e observavel no banco — o mock provaria apenas que o metodo foi
 * chamado. O {@code ORDER BY d.ordinal ASC, d.key ASC} (RF-MR-05) tem de estar na consulta, nao no
 * consumidor.</p>
 *
 * <p>Os demais blocos de {@code MetadataFieldTypeIT} (definicao, imutabilidade do ADENDO-01, guarda
 * de regex, validacao de entrada, DELETE com lookup) entram na F7 (BE-27/BE-32); este arquivo nasce
 * aqui apenas com o que o BE-13 precisa provar.</p>
 */
class MetadataFieldTypeIT extends AbstractIT {

    private static final UUID COMPANY = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID TYPE_ORDERED = UUID.fromString("c0000000-0000-4000-8000-000000000002");
    private static final UUID TYPE_TARGET = UUID.fromString("c0000000-0000-4000-8000-000000000003");
    private static final UUID TYPE_LOOKUP_HOLDER = UUID.fromString("c0000000-0000-4000-8000-000000000004");
    private static final UUID TYPE_EMPTY = UUID.fromString("c0000000-0000-4000-8000-000000000005");

    @Autowired
    private MetadataDefinitionRepository definitionRepository;

    @BeforeEach
    void seedTypes() {
        resetDatabase();
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                COMPANY, "Metadata Fixture Company", "Metadata Fixture Company", "91000000000001",
                "metadata-fixture-company", "metadata-fixture-company@example.invalid");
        insertType(TYPE_ORDERED, "CONTRATO", "Contrato");
        insertType(TYPE_TARGET, "CLIENTE", "Cliente");
        insertType(TYPE_LOOKUP_HOLDER, "PROCURACAO", "Procuracao");
        insertType(TYPE_EMPTY, "SEM_CAMPOS", "Sem campos");
    }

    private void insertType(UUID id, String code, String name) {
        jdbcTemplate.update("INSERT INTO document_type (id, company_id, code, name, status) "
                + "VALUES (?, ?, ?, ?, 'ACTIVE')", id, COMPANY, code, name);
    }

    private void insertField(UUID id, UUID typeId, String key, int ordinal, UUID lookupTypeId) {
        jdbcTemplate.update("INSERT INTO metadata_definition (id, document_type_id, field_key, label, "
                        + "field_type, is_required, ordinal, is_multi, searchable, lookup_type_id, value_rules) "
                        + "VALUES (?, ?, ?, ?, 'TEXT', FALSE, ?, FALSE, FALSE, ?, '{}'::jsonb)",
                id, typeId, key, key, ordinal, lookupTypeId);
    }

    @Test
    @DisplayName("whenFieldsShareOrdinal_thenFindByTypeOrdersByOrdinalThenKey")
    void whenFieldsShareOrdinal_thenFindByTypeOrdersByOrdinalThenKey() {
        insertField(UUID.randomUUID(), TYPE_ORDERED, "B_VALOR", 10, null);
        insertField(UUID.randomUUID(), TYPE_ORDERED, "A_VALOR", 10, null);
        insertField(UUID.randomUUID(), TYPE_ORDERED, "Z_PRIMEIRO", 0, null);

        List<String> keys = definitionRepository.findByType(TYPE_ORDERED).stream()
                .map(MetadataDefinitionEntity::getKey)
                .toList();

        assertThat(keys).containsExactly("Z_PRIMEIRO", "A_VALOR", "B_VALOR");
    }

    @Test
    @DisplayName("whenTypeHasNoFields_thenFindByTypeReturnsEmptyList")
    void whenTypeHasNoFields_thenFindByTypeReturnsEmptyList() {
        assertThat(definitionRepository.findByType(TYPE_EMPTY)).isEmpty();
    }

    @Test
    @DisplayName("whenFieldPointsToType_thenExistsByLookupTypeIdTrue")
    void whenFieldPointsToType_thenExistsByLookupTypeIdTrue() {
        insertField(UUID.randomUUID(), TYPE_LOOKUP_HOLDER, "CLIENTE_ID", 0, TYPE_TARGET);

        assertThat(definitionRepository.existsByLookupTypeId(TYPE_TARGET)).isTrue();
        assertThat(definitionRepository.existsByLookupTypeId(TYPE_LOOKUP_HOLDER)).isFalse();
    }

    @Test
    @DisplayName("whenNoFieldPointsToType_thenExistsByLookupTypeIdFalse")
    void whenNoFieldPointsToType_thenExistsByLookupTypeIdFalse() {
        assertThat(definitionRepository.existsByLookupTypeId(TYPE_TARGET)).isFalse();
    }
}
