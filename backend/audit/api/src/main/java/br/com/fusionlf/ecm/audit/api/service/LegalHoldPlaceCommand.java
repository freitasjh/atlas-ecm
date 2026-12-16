package br.com.fusionlf.ecm.audit.api.service;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Caller-owned facts of one legal-hold placement (C-11/ADR-001, SPEC section
 * 5.5). Actor identity is NOT a component by construction: the impl derives
 * {@code placed_by} from the ambient company context, so a caller cannot
 * supply it at all.
 *
 * <p>Shapes (SPEC section 3): <b>tenant-wide</b> = resourceType, resourceId and
 * documentTypeId all {@code null} (PLATFORM_ADMIN only); <b>resource</b> =
 * resourceType + resourceId both set; <b>type</b> = documentTypeId set. A
 * resourceType without resourceId (or the reverse) is not a shape and is
 * rejected by the impl.
 *
 * @param companyId      target tenant; {@code null} means the ambient context
 *                       tenant. A foreign value is honored only for a
 *                       PLATFORM_ADMIN actor (non-platform -&gt; 404 CROSS_TENANT)
 * @param resourceType   target type when the hold cuts by resource, or {@code null}
 * @param resourceId     target id when the hold cuts by resource, or {@code null}
 * @param documentTypeId target document type when the hold cuts by type, or {@code null}
 * @param reason         mandatory human motive (non-blank after trim; DB CHECK mirrors it)
 * @param expiresAt      optional expiry; when present it must be in the future
 */
public record LegalHoldPlaceCommand(UUID companyId,
                                    String resourceType,
                                    UUID resourceId,
                                    UUID documentTypeId,
                                    String reason,
                                    OffsetDateTime expiresAt) {
}
