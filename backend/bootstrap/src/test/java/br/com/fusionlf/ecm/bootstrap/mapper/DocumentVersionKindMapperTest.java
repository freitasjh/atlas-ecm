package br.com.fusionlf.ecm.bootstrap.mapper;

import br.com.fusionlf.ecm.document.api.domain.DocumentVersion;
import br.com.fusionlf.ecm.document.api.domain.VersionKind;
import br.com.fusionlf.ecm.document.api.events.VersionCreated;
import br.com.fusionlf.ecm.document.impl.entity.DocumentVersionEntity;
import br.com.fusionlf.ecm.document.impl.mapper.DocumentDomainMapper;
import br.com.fusionlf.ecm.document.web.internal.dto.VersionResponseDTO;
import br.com.fusionlf.ecm.document.web.internal.mapper.DocumentWebMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-06 / RF-C06-02 — the additive {@code versionKind} survives entity → domain → DTO.
 *
 * <p>Lives in {@code bootstrap} because it is the only module with both mapper dependencies on the
 * test classpath; it is a plain unit test (no Spring, no Docker) that also pins the unchanged
 * integer {@code version} and the seven-component {@code VersionCreated} event.</p>
 */
class DocumentVersionKindMapperTest {

    private final DocumentDomainMapper domainMapper = DocumentDomainMapper.of();
    private final DocumentWebMapper webMapper = DocumentWebMapper.of();

    @Test
    @DisplayName("MAJOR survives entity -> domain -> DTO and version stays an int")
    void whenMajorEntity_thenDomainAndDtoExposeMajor() {
        DocumentVersion domain = domainMapper.toDomain(entity(VersionKind.MAJOR, 7));

        assertThat(domain.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(domain.getVersionNumber()).isEqualTo(7);

        VersionResponseDTO dto = webMapper.toResponseDTO(domain);

        assertThat(dto.getVersionKind()).isEqualTo(VersionKind.MAJOR);
        assertThat(dto.getVersion()).isEqualTo(7);
    }

    @Test
    @DisplayName("MINOR survives entity -> domain -> DTO")
    void whenMinorEntity_thenDomainAndDtoExposeMinor() {
        DocumentVersion domain = domainMapper.toDomain(entity(VersionKind.MINOR, 3));

        assertThat(domain.getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(webMapper.toResponseDTO(domain).getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(webMapper.toResponseDTO(domain).getVersion()).isEqualTo(3);
    }

    @Test
    @DisplayName("legacy rows without a kind default to MINOR at both mapper boundaries")
    void whenKindIsNull_thenMappersFallBackToMinor() {
        DocumentVersionEntity legacy = entity(VersionKind.MAJOR, 1);
        legacy.setVersionKind(null);
        DocumentVersion domain = domainMapper.toDomain(legacy);
        assertThat(domain.getVersionKind()).isEqualTo(VersionKind.MINOR);

        DocumentVersion domainWithoutKind = new DocumentVersion();
        domainWithoutKind.setVersionKind(null);
        assertThat(webMapper.toResponseDTO(domainWithoutKind).getVersionKind())
                .isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("new transport objects are MINOR by default")
    void whenObjectsAreNew_thenDefaultKindIsMinor() {
        assertThat(new DocumentVersionEntity().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(new DocumentVersion().getVersionKind()).isEqualTo(VersionKind.MINOR);
        assertThat(new VersionResponseDTO().getVersionKind()).isEqualTo(VersionKind.MINOR);
    }

    @Test
    @DisplayName("VersionCreated keeps its seven components")
    void whenEventContractChecked_thenSevenComponentsRemain() {
        VersionCreated event = new VersionCreated(UUID.randomUUID(), 4, "a".repeat(64),
                "application/pdf", 12L, UUID.randomUUID(), Instant.now());

        assertThat(VersionCreated.class.getRecordComponents()).hasSize(7);
        assertThat(event.version()).isEqualTo(4);
    }

    private DocumentVersionEntity entity(VersionKind kind, int versionNumber) {
        DocumentVersionEntity entity = new DocumentVersionEntity();
        entity.setDocumentId(UUID.randomUUID());
        entity.setVersionNumber(versionNumber);
        entity.setContentHash("a".repeat(64));
        entity.setSizeBytes(12L);
        entity.setMimeType("application/pdf");
        entity.setStorageKey("it/version-kind/" + UUID.randomUUID());
        entity.setMetadataJson("{}");
        entity.setVersionKind(kind);
        return entity;
    }
}
