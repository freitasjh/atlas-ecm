package br.com.fusionlf.ecm.organization.api.events;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Contract of {@code GroupMemberRemoved} (SPEC §5.1 / RF-SEC-16).
 *
 * <p>The event means "left the group". It carries no revocation intent: direct
 * grants are preserved and the group grant rows are <b>not</b> deleted. Only the
 * group subject stops counting, because {@code group_member} is gone and
 * {@code GroupMembershipQuery} no longer returns the group for that membership.</p>
 */
class GroupMemberRemovedTest {

    @Test
    @DisplayName("whenSameIds_thenIdempotencyKeyIsDeterministic")
    void whenSameIds_thenIdempotencyKeyIsDeterministic() {
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        GroupMemberRemoved first = new GroupMemberRemoved(companyId, groupId, companyUserId, by);
        GroupMemberRemoved replay = new GroupMemberRemoved(companyId, groupId, companyUserId, by);

        assertThat(first.idempotencyKey()).isEqualTo(replay.idempotencyKey());
        assertThat(first.idempotencyKey()).isEqualTo(groupId + ":" + companyUserId + ":removed:v1");
    }

    @Test
    @DisplayName("whenDifferentMember_thenIdempotencyKeyDiffers")
    void whenDifferentMember_thenIdempotencyKeyDiffers() {
        UUID groupId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        GroupMemberRemoved first = new GroupMemberRemoved(UUID.randomUUID(), groupId, UUID.randomUUID(), by);
        GroupMemberRemoved second = new GroupMemberRemoved(UUID.randomUUID(), groupId, UUID.randomUUID(), by);

        assertThat(first.idempotencyKey()).isNotEqualTo(second.idempotencyKey());
    }

    @Test
    @DisplayName("whenBuilt_thenPayloadIsMinimalAndPiiFree")
    void whenBuilt_thenPayloadIsMinimalAndPiiFree() {
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        GroupMemberRemoved event = new GroupMemberRemoved(companyId, groupId, companyUserId, by);

        assertThat(event.getEventId()).isNotNull();
        assertThat(event.getVersion()).isEqualTo(1);
        assertThat(event.getCompanyId()).isEqualTo(companyId);
        assertThat(event.getGroupId()).isEqualTo(groupId);
        assertThat(event.getCompanyUserId()).isEqualTo(companyUserId);
        assertThat(event.getBy()).isEqualTo(by);
        assertThat(event.getAt()).isInstanceOf(Instant.class);
        assertThat(event.getClass().getDeclaredFields())
                .allSatisfy(field -> assertThat(field.getType()).isIn(UUID.class, int.class, Instant.class));
    }

    @Test
    @DisplayName("whenSiblingLifecycleEvents_thenTimestampIsInstantAndNotLocalDateTime")
    void whenSiblingLifecycleEvents_thenTimestampIsInstantAndNotLocalDateTime() {
        UUID companyId = UUID.randomUUID();
        UUID groupId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        // the whole group/membership lifecycle family is Instant-based: a LocalDateTime
        // here would make the event payload serialization differ from its siblings
        for (Object event : new Object[]{
                new GroupMemberRemoved(companyId, groupId, companyUserId, by),
                new GroupDeleted(companyId, groupId, by)}) {
            assertThat(timestampFieldType(event.getClass())).isEqualTo(Instant.class);
            assertThat(java.util.Arrays.stream(event.getClass().getDeclaredFields())
                    .map(java.lang.reflect.Field::getType))
                    .doesNotContain(java.time.LocalDateTime.class);
        }
    }

    private static Class<?> timestampFieldType(Class<?> eventType) {
        return java.util.Arrays.stream(eventType.getDeclaredFields())
                .filter(field -> field.getName().equals("at"))
                .map(java.lang.reflect.Field::getType)
                .findFirst()
                .orElseThrow(() -> new AssertionError(eventType.getSimpleName() + " must declare an 'at' field"));
    }

    @Test
    @DisplayName("whenTwoInstances_thenEventIdDiffers")
    void whenTwoInstances_thenEventIdDiffers() {
        UUID groupId = UUID.randomUUID();
        UUID companyUserId = UUID.randomUUID();
        UUID by = UUID.randomUUID();

        assertThat(new GroupMemberRemoved(UUID.randomUUID(), groupId, companyUserId, by).getEventId())
                .isNotEqualTo(new GroupMemberRemoved(UUID.randomUUID(), groupId, companyUserId, by).getEventId());
    }
}
