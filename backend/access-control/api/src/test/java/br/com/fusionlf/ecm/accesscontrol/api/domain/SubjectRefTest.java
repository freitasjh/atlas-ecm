package br.com.fusionlf.ecm.accesscontrol.api.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubjectRefTest {

    @Test
    void whenTwoSubjects_thenThrowInvariant() {
        UUID userId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        assertThatThrownBy(() -> new SubjectRef(SubjectType.USER, userId, groupId))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void whenEveryone_thenSingleSubject() {
        SubjectRef ref = SubjectRef.everyone();
        assertThat(ref.type()).isEqualTo(SubjectType.EVERYONE);
        assertThat(ref.companyUserId()).isNull();
        assertThat(ref.groupId()).isNull();
    }

    @Test
    void whenOfUser_thenSingleSubject() {
        UUID userId = UUID.randomUUID();
        SubjectRef ref = SubjectRef.ofUser(userId);
        assertThat(ref.type()).isEqualTo(SubjectType.USER);
        assertThat(ref.companyUserId()).isEqualTo(userId);
        assertThat(ref.groupId()).isNull();
    }

    @Test
    void whenOfGroup_thenSingleSubject() {
        UUID groupId = UUID.randomUUID();
        SubjectRef ref = SubjectRef.ofGroup(groupId);
        assertThat(ref.type()).isEqualTo(SubjectType.GROUP);
        assertThat(ref.groupId()).isEqualTo(groupId);
        assertThat(ref.companyUserId()).isNull();
    }

    @Test
    void whenNoSubject_thenThrowInvariant() {
        assertThatThrownBy(() -> new SubjectRef(SubjectType.USER, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
