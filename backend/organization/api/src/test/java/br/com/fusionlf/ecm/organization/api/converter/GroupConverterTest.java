package br.com.fusionlf.ecm.organization.api.converter;

import br.com.fusionlf.ecm.organization.api.domain.Group;
import br.com.fusionlf.ecm.organization.api.domain.GroupStatus;
import br.com.fusionlf.ecm.organization.api.domain.GroupType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GroupConverterTest {

    private final GroupConverter converter = GroupConverter.of();

    @Test
    @DisplayName("whenCopy_thenReturnEqualIndependentInstance")
    void whenCopy_thenReturnEqualIndependentInstance() {
        Group source = new Group();
        source.setId(UUID.randomUUID());
        source.setCompanyId(UUID.randomUUID());
        source.setCode("FINANCEIRO");
        source.setName("Financeiro");
        source.setStatus(GroupStatus.ACTIVE);
        source.setType(GroupType.CUSTOM);
        source.setMemberCount(3L);

        Group copy = converter.copy(source);

        assertThat(copy).isNotSameAs(source);
        assertThat(copy.getId()).isEqualTo(source.getId());
        assertThat(copy.getCode()).isEqualTo("FINANCEIRO");
        assertThat(copy.getMemberCount()).isEqualTo(3L);
        assertThat(converter.copy(null)).isNull();
    }

    @Test
    @DisplayName("whenToStatus_thenParseCaseInsensitive")
    void whenToStatus_thenParseCaseInsensitive() {
        assertThat(converter.toStatus("active")).isEqualTo(GroupStatus.ACTIVE);
        assertThat(converter.toStatus("BLOCKED")).isEqualTo(GroupStatus.BLOCKED);
        assertThat(converter.toStatus(null)).isNull();
        assertThat(converter.toType("system")).isEqualTo(GroupType.SYSTEM);
        assertThat(converter.toType(null)).isNull();
    }
}
