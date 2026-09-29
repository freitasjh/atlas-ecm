package br.com.fusionlf.ecm.accesscontrol.web.internal.mapper;

import br.com.fusionlf.ecm.accesscontrol.api.domain.AclCapabilities;
import br.com.fusionlf.ecm.accesscontrol.api.domain.AclPayloadContract;
import br.com.fusionlf.ecm.accesscontrol.api.domain.GrantView;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionDeleteCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionLevel;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionReplaceCommand;
import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantListResponseDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveItemDTO;
import br.com.fusionlf.ecm.accesscontrol.web.internal.dto.GrantSaveRequestDTO;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodePermissionWebMapperTest {

    private static final UUID COMPANY = UUID.fromString("00000000-0000-0000-0000-00000000c001");
    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-00000000c002");
    private static final UUID RESOURCE = UUID.fromString("00000000-0000-0000-0000-00000000c003");

    private final NodePermissionWebMapper mapper = NodePermissionWebMapper.of();
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    private GrantSaveItemDTO item(SubjectType type, UUID userId, UUID groupId, PermissionLevel... permissions) {
        GrantSaveItemDTO dto = new GrantSaveItemDTO();
        dto.setSubjectType(type);
        dto.setSubjectUserId(userId);
        dto.setSubjectGroupId(groupId);
        dto.setPermissions(List.of(permissions));
        return dto;
    }

    private GrantSaveRequestDTO request(String idempotencyKey, Boolean confirm, GrantSaveItemDTO... items) {
        GrantSaveRequestDTO request = new GrantSaveRequestDTO();
        request.setIdempotencyKey(idempotencyKey);
        request.setConfirmPublicExposure(confirm);
        request.setGrants(List.of(items));
        return request;
    }

    @Test
    @DisplayName("whenSingleSubject_thenValid")
    void whenSingleSubject_thenValid() {
        assertThat(validator.validate(item(SubjectType.USER, UUID.randomUUID(), null,
                PermissionLevel.READ))).isEmpty();
        assertThat(validator.validate(item(SubjectType.GROUP, null, UUID.randomUUID(),
                PermissionLevel.READ, PermissionLevel.WRITE))).isEmpty();
        assertThat(validator.validate(item(SubjectType.EVERYONE, null, null,
                PermissionLevel.READ))).isEmpty();
    }

    @Test
    @DisplayName("whenTwoSubjects_thenInvalid")
    void whenTwoSubjects_thenInvalid() {
        GrantSaveItemDTO dto = item(SubjectType.USER, UUID.randomUUID(), UUID.randomUUID(),
                PermissionLevel.READ);

        assertThat(validator.validate(dto))
                .anyMatch(violation -> violation.getMessage().contains("subjectType"));
    }

    @Test
    @DisplayName("when200Items_thenBeanValidCapIsServiceConcern")
    void when200Items_thenBeanValidCapIsServiceConcern() {
        GrantSaveRequestDTO request = new GrantSaveRequestDTO();
        List<GrantSaveItemDTO> grants = new ArrayList<>();
        for (int i = 0; i < 200; i++) {
            grants.add(item(SubjectType.EVERYONE, null, null, PermissionLevel.READ));
        }
        request.setGrants(grants);

        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    @DisplayName("whenMissingGrants_thenBeanValidationRejects")
    void whenMissingGrants_thenBeanValidationRejects() {
        assertThat(validator.validate(new GrantSaveRequestDTO()))
                .anyMatch(violation -> "grants".equals(violation.getPropertyPath().toString()));
    }

    @Test
    @DisplayName("whenCanonicalPayload_thenCommandUsesCumulativeCapabilitiesAndCanonicalContract")
    void whenCanonicalPayload_thenCommandUsesCumulativeCapabilitiesAndCanonicalContract() {
        UUID subject = UUID.randomUUID();
        GrantSaveRequestDTO request = request("key-1", null,
                item(SubjectType.USER, subject, null, PermissionLevel.READ, PermissionLevel.WRITE));

        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY,
                ACTOR, request);

        assertThat(command.companyId()).isEqualTo(COMPANY);
        assertThat(command.resourceType()).isEqualTo(ResourceType.FOLDER);
        assertThat(command.resourceId()).isEqualTo(RESOURCE);
        assertThat(command.actorCompanyUserId()).isEqualTo(ACTOR);
        assertThat(command.idempotencyKey()).isEqualTo("key-1");
        assertThat(command.contract()).isEqualTo(AclPayloadContract.CANONICAL);
        assertThat(command.grants()).hasSize(1);
        assertThat(command.grants().get(0).subject().companyUserId()).isEqualTo(subject);
        assertThat(command.grants().get(0).capabilities().names()).containsExactly("READ", "WRITE");
        assertThat(command.grants().get(0).capabilities().isCumulative()).isTrue();
    }

    @Test
    @DisplayName("whenIsolatedUpperLevel_thenDomainAcceptsItAndServiceRejectsAsSemantic")
    void whenIsolatedUpperLevel_thenDomainAcceptsItAndServiceRejectsAsSemantic() {
        GrantSaveRequestDTO request = request("key-1", null,
                item(SubjectType.EVERYONE, null, null, PermissionLevel.WRITE));

        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY,
                ACTOR, request);

        assertThat(command.grants().get(0).capabilities().isCumulative()).isFalse();
    }

    @Test
    @DisplayName("whenGrantHasNoCapabilityAtAll_thenStructural400")
    void whenGrantHasNoCapabilityAtAll_thenStructural400() {
        GrantSaveItemDTO item = new GrantSaveItemDTO();
        item.setSubjectType(SubjectType.EVERYONE);

        assertThatThrownBy(() -> mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", null, item)))
                .isInstanceOfSatisfying(AclPayloadException.class,
                        failure -> assertThat(failure.getCode())
                                .isEqualTo(AclPayloadException.PERMISSIONS_REQUIRED));
    }

    @Test
    @DisplayName("whenIdempotencyKeyMissing_thenStructural400BeforeAnySemanticCheck")
    void whenIdempotencyKeyMissing_thenStructural400BeforeAnySemanticCheck() {
        GrantSaveItemDTO legacy = item(SubjectType.EVERYONE, null, null);
        legacy.setLevel(PermissionLevel.MANAGE);

        assertThatThrownBy(() -> mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("  ", null, legacy)))
                .isInstanceOfSatisfying(AclPayloadException.class,
                        failure -> assertThat(failure.getCode())
                                .isEqualTo(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED));
    }

    @Test
    @DisplayName("whenLegacyLevelShape_thenMarkedNonCanonicalAndNeverConvertedToAuthorization")
    void whenLegacyLevelShape_thenMarkedNonCanonicalAndNeverConvertedToAuthorization() {
        GrantSaveItemDTO legacy = new GrantSaveItemDTO();
        legacy.setSubjectType(SubjectType.EVERYONE);
        legacy.setLevel(PermissionLevel.MANAGE);

        assertThat(legacy.hasLegacyLevelShape()).isTrue();
        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, legacy));

        assertThat(command.nonCanonicalShape()).isTrue();
        assertThat(command.grants().get(0).capabilities().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("whenLegacyBooleanShape_thenMarkedNonCanonical")
    void whenLegacyBooleanShape_thenMarkedNonCanonical() {
        GrantSaveItemDTO legacy = new GrantSaveItemDTO();
        legacy.setSubjectType(SubjectType.EVERYONE);
        legacy.setRead(true);
        legacy.setWrite(true);

        assertThat(mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, legacy)).nonCanonicalShape()).isTrue();
    }

    @Test
    @DisplayName("whenCanonicalPayloadAlsoCarriesLegacyShape_thenMarkedNonCanonical")
    void whenCanonicalPayloadAlsoCarriesLegacyShape_thenMarkedNonCanonical() {
        GrantSaveItemDTO mixed = item(SubjectType.EVERYONE, null, null, PermissionLevel.READ);
        mixed.setLevel(PermissionLevel.READ);

        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, mixed));

        assertThat(command.nonCanonicalShape())
                .as("a mixed payload must never reach the grant table as a valid capability set")
                .isTrue();
    }

    @Test
    @DisplayName("the mapper never answers 404/403/409/422, only structural 400")
    void whenMapperClassifies_thenOnlyStructural400() {
        GrantSaveItemDTO legacy = new GrantSaveItemDTO();
        legacy.setSubjectType(SubjectType.EVERYONE);
        legacy.setLevel(PermissionLevel.READ);

        assertThat(catchThrowable(() -> mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, legacy)))).isNull();
    }

    @Test
    @DisplayName("whenCanonicalPayload_thenCommandIsNotMarkedNonCanonical")
    void whenCanonicalPayload_thenCommandIsNotMarkedNonCanonical() {
        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, item(SubjectType.EVERYONE, null, null, PermissionLevel.READ)));

        assertThat(command.nonCanonicalShape()).isFalse();
    }

    @Test
    @DisplayName("whenEmptyPermissions_thenServiceStructural400AndNotLegacy422")
    void whenEmptyPermissions_thenServiceStructural400AndNotLegacy422() {
        GrantSaveItemDTO item = item(SubjectType.EVERYONE, null, null);

        PermissionReplaceCommand command = mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", true, item));

        assertThat(command.grants().get(0).capabilities().isEmpty()).isTrue();
    }

    @Test
    @DisplayName("whenDeleteWithoutIdempotencyKey_thenStructural400")
    void whenDeleteWithoutIdempotencyKey_thenStructural400() {
        assertThatThrownBy(() -> mapper.toDeleteCommand(ResourceType.DOCUMENT, RESOURCE, UUID.randomUUID(),
                COMPANY, ACTOR, null))
                .isInstanceOfSatisfying(AclPayloadException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo(AclPayloadException.IDEMPOTENCY_KEY_REQUIRED);
                    assertThat(failure.getHttpStatus().value()).isEqualTo(400);
                });
    }

    @Test
    @DisplayName("whenDeleteWithIdempotencyKey_thenCanonicalCommand")
    void whenDeleteWithIdempotencyKey_thenCanonicalCommand() {
        UUID grantId = UUID.randomUUID();

        PermissionDeleteCommand command = mapper.toDeleteCommand(ResourceType.DOCUMENT, RESOURCE, grantId,
                COMPANY, ACTOR, " key-2 ");

        assertThat(command.grantId()).isEqualTo(grantId);
        assertThat(command.idempotencyKey()).isEqualTo("key-2");
        assertThat(command.contract()).isEqualTo(AclPayloadContract.CANONICAL);
    }

    @Test
    @DisplayName("whenMapperRoundTrip_thenSameValues")
    void whenMapperRoundTrip_thenSameValues() {
        UUID subject = UUID.randomUUID();
        GrantView view = new GrantView(UUID.randomUUID(), SubjectType.USER, subject, null,
                "Maria", PermissionLevel.MANAGE, UUID.randomUUID(), Instant.now());

        GrantListResponseDTO response = mapper.toListResponse(ResourceType.FOLDER, RESOURCE, true, List.of(view),
                List.of(PermissionWarning.everyonePublicExposure()));

        assertThat(response.getResourceType()).isEqualTo(ResourceType.FOLDER);
        assertThat(response.getResourceId()).isEqualTo(RESOURCE);
        assertThat(response.isInheritPermissions()).isTrue();
        assertThat(response.getGrants()).hasSize(1);
        assertThat(response.getGrants().get(0).getSubjectLabel()).isEqualTo("Maria");
        assertThat(response.getWarnings()).hasSize(1);
        assertThat(response.getWarnings().get(0).getCode())
                .isEqualTo(PermissionWarning.EVERYONE_PUBLIC_EXPOSURE);
        assertThat(response.getWarnings().get(0).getSubjectType()).isEqualTo(SubjectType.EVERYONE);
    }

    @Test
    @DisplayName("whenNoWarning_thenEmptyListNeverNull")
    void whenNoWarning_thenEmptyListNeverNull() {
        GrantListResponseDTO response = mapper.toListResponse(ResourceType.FOLDER, RESOURCE, false, null, null);

        assertThat(response.getGrants()).isEmpty();
        assertThat(response.getWarnings()).isEmpty();
        assertThat(mapper.toViewDTO(null)).isNull();
    }

    @Test
    @DisplayName("whenNullSubjectType_thenStructural400")
    void whenNullSubjectType_thenStructural400() {
        assertThatThrownBy(() -> mapper.toReplaceCommand(ResourceType.FOLDER, RESOURCE, COMPANY, ACTOR,
                request("key-1", null, new GrantSaveItemDTO())))
                .isInstanceOfSatisfying(AclPayloadException.class,
                        failure -> assertThat(failure.getCode())
                                .isEqualTo(AclPayloadException.PERMISSIONS_REQUIRED));
    }

    @Test
    @DisplayName("whenCumulativeSubset_thenDerivedLevelIsTheHighestCapability")
    void whenCumulativeSubset_thenDerivedLevelIsTheHighestCapability() {
        assertThat(AclCapabilities.of(List.of(PermissionLevel.READ, PermissionLevel.WRITE)).level())
                .isEqualTo(PermissionLevel.WRITE);
        assertThat(AclCapabilities.of(List.of(PermissionLevel.READ, PermissionLevel.WRITE,
                PermissionLevel.DELETE, PermissionLevel.MANAGE)).level()).isEqualTo(PermissionLevel.MANAGE);
    }
}
