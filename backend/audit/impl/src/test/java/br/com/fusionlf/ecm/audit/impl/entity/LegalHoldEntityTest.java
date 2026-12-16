package br.com.fusionlf.ecm.audit.impl.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit mapping gate for {@link LegalHoldEntity} (RT-002, TDD-first):
 * reflection only, no Spring, no database. Pins the 11 frozen columns of
 * migration {@code V20261218001} (SPEC §5.1/§5.5/§5.6) and the standalone
 * entity shape (no {@code BaseEntity}, no {@code @GeneratedValue}).
 */
class LegalHoldEntityTest {

    private static final Set<String> FROZEN_COLUMNS = Set.of(
            "hold_id", "company_id", "resource_type", "resource_id", "document_type_id",
            "reason", "placed_by", "placed_at", "expires_at", "released_at", "released_by");

    private static final Set<String> NOT_NULL_COLUMNS = Set.of(
            "hold_id", "company_id", "reason", "placed_by", "placed_at");

    @Test
    @DisplayName("entity is standalone on legal_hold with exactly the 11 frozen columns")
    void whenInspected_thenStandaloneTableAndExactlyFrozenColumns() {
        assertThat(LegalHoldEntity.class.isAnnotationPresent(Entity.class)).isTrue();
        assertThat(LegalHoldEntity.class.getAnnotation(Table.class).name())
                .isEqualTo("legal_hold");
        assertThat(LegalHoldEntity.class.getSuperclass())
                .as("standalone entity: must NOT extend BaseEntity (SPEC §5.5/§5.6)")
                .isEqualTo(Object.class);

        Map<String, Field> fieldsByColumn = fieldsByColumn();
        assertThat(fieldsByColumn.keySet())
                .as("exactly the 11 frozen columns, no BaseEntity extras")
                .containsExactlyInAnyOrderElementsOf(FROZEN_COLUMNS);
        assertThat(fieldsByColumn).hasSize(11);
    }

    @Test
    @DisplayName("@Id sits on hold_id without @GeneratedValue (service generates the UUID)")
    void whenInspected_thenIdOnHoldIdWithoutGeneratedValue() throws NoSuchFieldException {
        Field holdId = LegalHoldEntity.class.getDeclaredField("holdId");
        assertThat(holdId.isAnnotationPresent(Id.class)).isTrue();
        assertThat(holdId.isAnnotationPresent(GeneratedValue.class)).isFalse();
        assertThat(holdId.getAnnotation(Column.class).name()).isEqualTo("hold_id");
        assertThat(holdId.getType()).isEqualTo(UUID.class);
    }

    @Test
    @DisplayName("nullability and lengths mirror V20261218001; reason is TEXT")
    void whenInspected_thenNullabilityLengthsAndReasonText() {
        Map<String, Field> fieldsByColumn = fieldsByColumn();
        for (String column : FROZEN_COLUMNS) {
            boolean nullable = fieldsByColumn.get(column).getAnnotation(Column.class).nullable();
            assertThat(nullable)
                    .as("column %s nullable flag must mirror V20261218001", column)
                    .isEqualTo(!NOT_NULL_COLUMNS.contains(column));
        }
        assertThat(fieldsByColumn.get("resource_type").getAnnotation(Column.class).length()).isEqualTo(64);
        assertThat(fieldsByColumn.get("reason").getAnnotation(Column.class).columnDefinition()).isEqualTo("TEXT");
        assertThat(fieldsByColumn.get("reason").getType()).isEqualTo(String.class);
    }

    @Test
    @DisplayName("manual getters/setters round-trip every field (no Lombok)")
    void whenFieldsSet_thenGettersReturnSameValues() {
        LegalHoldEntity entity = new LegalHoldEntity();
        UUID holdId = UUID.randomUUID();
        UUID companyId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        UUID documentTypeId = UUID.randomUUID();
        UUID placedBy = UUID.randomUUID();
        UUID releasedBy = UUID.randomUUID();
        OffsetDateTime placedAt = OffsetDateTime.parse("2026-12-18T10:00:00Z");

        entity.setHoldId(holdId);
        entity.setCompanyId(companyId);
        entity.setResourceType("DOCUMENT");
        entity.setResourceId(resourceId);
        entity.setDocumentTypeId(documentTypeId);
        entity.setReason("litigation 123");
        entity.setPlacedBy(placedBy);
        entity.setPlacedAt(placedAt);
        entity.setExpiresAt(placedAt.plusYears(1));
        entity.setReleasedAt(placedAt.plusMonths(2));
        entity.setReleasedBy(releasedBy);

        assertThat(entity.getHoldId()).isEqualTo(holdId);
        assertThat(entity.getCompanyId()).isEqualTo(companyId);
        assertThat(entity.getResourceType()).isEqualTo("DOCUMENT");
        assertThat(entity.getResourceId()).isEqualTo(resourceId);
        assertThat(entity.getDocumentTypeId()).isEqualTo(documentTypeId);
        assertThat(entity.getReason()).isEqualTo("litigation 123");
        assertThat(entity.getPlacedBy()).isEqualTo(placedBy);
        assertThat(entity.getPlacedAt()).isEqualTo(placedAt);
        assertThat(entity.getExpiresAt()).isEqualTo(placedAt.plusYears(1));
        assertThat(entity.getReleasedAt()).isEqualTo(placedAt.plusMonths(2));
        assertThat(entity.getReleasedBy()).isEqualTo(releasedBy);
    }

    @Test
    @DisplayName("every persistent field has a manual getter and setter")
    void whenInspected_thenEveryFieldHasGetterAndSetter() {
        Set<String> missing = new LinkedHashSet<>();
        for (Field field : LegalHoldEntity.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            String suffix = Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);
            if (!hasMethod("get" + suffix) && !hasMethod("is" + suffix)) {
                missing.add(field.getName() + " getter");
            }
            if (!hasMethod("set" + suffix)) {
                missing.add(field.getName() + " setter");
            }
        }
        assertThat(missing).as("manual accessors required (no Lombok)").isEmpty();
    }

    private static boolean hasMethod(String name) {
        for (Method method : LegalHoldEntity.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Map<String, Field> fieldsByColumn() {
        Map<String, Field> byColumn = new LinkedHashMap<>();
        for (Field field : LegalHoldEntity.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isTransient(field.getModifiers())) {
                continue;
            }
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                byColumn.put(column.name(), field);
            }
        }
        return byColumn;
    }
}
