package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CanonicalAclFingerprintTest {

    private static final UUID COMPANY_ID = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID RESOURCE_ID = UUID.fromString("c0000000-0000-4000-8000-000000000002");
    private static final UUID SUBJECT_A = UUID.fromString("c0000000-0000-4000-8000-000000000003");
    private static final UUID SUBJECT_B = UUID.fromString("c0000000-0000-4000-8000-000000000004");

    @Test
    @DisplayName("whenEquivalentPayloadsDifferInOrderAndContainDuplicates_thenFingerprintIsDeterministic")
    void whenEquivalentPayloadsDifferInOrderAndContainDuplicates_thenFingerprintIsDeterministic() {
        List<CanonicalAclFingerprint.GrantInput> first = List.of(
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_B, List.of("WRITE", "READ")),
                new CanonicalAclFingerprint.GrantInput("COMPANY_USER", SUBJECT_A, List.of("READ", "READ")),
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_B, List.of("READ", "WRITE")));
        List<CanonicalAclFingerprint.GrantInput> second = List.of(
                new CanonicalAclFingerprint.GrantInput("COMPANY_USER", SUBJECT_A, List.of("READ")),
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_B, List.of("READ", "WRITE")));

        String firstFingerprint = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, first, false);
        String secondFingerprint = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, second, false);

        assertThat(firstFingerprint).isEqualTo(secondFingerprint)
                .matches("[a-f0-9]{64}");
        assertThat(CanonicalAclFingerprint.canonicalJson(
                COMPANY_ID, ResourceType.FOLDER, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, first, false))
                .contains("\"permissions\":[\"READ\",\"WRITE\"]")
                .doesNotContain("email", "name", "password", "token", "secret", "payload");
    }

    @Test
    @DisplayName("whenUpperCapabilityIsIsolated_thenRejectCanonicalization")
    void whenUpperCapabilityIsIsolated_thenRejectCanonicalization() {
        assertThatThrownBy(() -> CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                List.of(new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("WRITE"))), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("READ");
    }

    @Test
    @DisplayName("whenCapabilitiesAreNotCumulative_thenRejectCanonicalization")
    void whenCapabilitiesAreNotCumulative_thenRejectCanonicalization() {
        assertThatThrownBy(() -> CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                List.of(new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("READ", "DELETE"))),
                false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cumulative");
    }

    @Test
    @DisplayName("whenEveryoneConfirmationIsMissingOrFalse_thenRejectCanonicalization")
    void whenEveryoneConfirmationIsMissingOrFalse_thenRejectCanonicalization() {
        assertThatThrownBy(() -> CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                List.of(new CanonicalAclFingerprint.GrantInput("EVERYONE", null, List.of("READ"))), false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("EVERYONE");
    }

    @Test
    @DisplayName("whenCompanyResourceActionOrConfirmationChanges_thenFingerprintChanges")
    void whenCompanyResourceActionOrConfirmationChanges_thenFingerprintChanges() {
        List<CanonicalAclFingerprint.GrantInput> grants = List.of(
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("READ")));
        List<CanonicalAclFingerprint.GrantInput> everyone = List.of(
                new CanonicalAclFingerprint.GrantInput("EVERYONE", null, List.of("READ")));

        String baseline = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, grants, false);
        String differentAction = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_DELETE, grants, false);
        String differentConfirmation = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, everyone, true);

        assertThat(differentAction).isNotEqualTo(baseline);
        assertThat(differentConfirmation).isNotEqualTo(baseline);
    }

    @Test
    @DisplayName("whenRequestIsSemanticallyInvalid_thenLenientFingerprintIsDeterministicAndDistinct")
    void whenRequestIsSemanticallyInvalid_thenLenientFingerprintIsDeterministicAndDistinct() {
        List<CanonicalAclFingerprint.GrantInput> isolatedWrite = List.of(
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("WRITE")));
        List<CanonicalAclFingerprint.GrantInput> readWrite = List.of(
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("WRITE", "READ")));
        List<CanonicalAclFingerprint.GrantInput> unconfirmedEveryone = List.of(
                new CanonicalAclFingerprint.GrantInput("EVERYONE", null, List.of("READ")));

        String rejectedIsolatedWrite = CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                isolatedWrite, false);
        String validReadWrite = CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                readWrite, false);
        String rejectedEveryone = CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                unconfirmedEveryone, false);

        assertThat(rejectedIsolatedWrite).matches("[a-f0-9]{64}").isNotEqualTo(validReadWrite);
        assertThat(rejectedEveryone).matches("[a-f0-9]{64}");
        assertThat(CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                List.of(new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("WRITE", "READ"))),
                false)).isEqualTo(validReadWrite);
    }

    @Test
    @DisplayName("whenPayloadIsValid_thenLenientAndStrictFingerprintsAreEqual")
    void whenPayloadIsValid_thenLenientAndStrictFingerprintsAreEqual() {
        List<CanonicalAclFingerprint.GrantInput> grants = List.of(
                new CanonicalAclFingerprint.GrantInput("USER", SUBJECT_A, List.of("READ", "WRITE")),
                new CanonicalAclFingerprint.GrantInput("EVERYONE", null, List.of("READ")));

        String strict = CanonicalAclFingerprint.fingerprint(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, grants, true);
        String lenient = CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, grants, true);

        assertThat(lenient).isEqualTo(strict);
        assertThat(CanonicalAclFingerprint.payloadHashForRejectedRequest(grants, true))
                .isEqualTo(CanonicalAclFingerprint.payloadHash(grants, true));
    }

    @Test
    @DisplayName("whenEveryoneConfirmationChanges_thenLenientFingerprintChanges")
    void whenEveryoneConfirmationChanges_thenLenientFingerprintChanges() {
        List<CanonicalAclFingerprint.GrantInput> everyone = List.of(
                new CanonicalAclFingerprint.GrantInput("EVERYONE", null, List.of("READ")));

        assertThat(CanonicalAclFingerprint.fingerprintForRejectedRequest(
                COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE, everyone, true))
                .isNotEqualTo(CanonicalAclFingerprint.fingerprintForRejectedRequest(
                        COMPANY_ID, ResourceType.DOCUMENT, RESOURCE_ID, AclOperationAction.GRANT_REPLACE,
                        everyone, false));
    }
}
