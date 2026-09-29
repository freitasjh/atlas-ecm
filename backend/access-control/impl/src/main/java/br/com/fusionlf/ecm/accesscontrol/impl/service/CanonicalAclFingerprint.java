package br.com.fusionlf.ecm.accesscontrol.impl.service;

import br.com.fusionlf.ecm.accesscontrol.api.domain.ResourceType;
import br.com.fusionlf.ecm.accesscontrol.api.domain.audit.AclOperationAction;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

public final class CanonicalAclFingerprint {

    private static final String COMPANY_USER = "COMPANY_USER";
    private static final String ORGANIZATION_GROUP = "ORGANIZATION_GROUP";
    private static final String EVERYONE = "EVERYONE";
    private static final String UNKNOWN = "UNKNOWN";

    private CanonicalAclFingerprint() {
    }

    public record GrantInput(String subjectType, UUID subjectId, Collection<String> permissions) {
    }

    public static String fingerprint(UUID companyId,
                                     ResourceType resourceType,
                                     UUID resourceId,
                                     AclOperationAction action,
                                     Collection<GrantInput> grants) {
        return fingerprint(companyId, resourceType, resourceId, action, grants, false);
    }

    public static String fingerprint(UUID companyId,
                                     ResourceType resourceType,
                                     UUID resourceId,
                                     AclOperationAction action,
                                     Collection<GrantInput> grants,
                                     boolean confirmPublicExposure) {
        return sha256(canonicalJson(companyId, resourceType, resourceId, action, grants, confirmPublicExposure));
    }

    /**
     * Canonical fingerprint of a request that is <em>semantically invalid</em> (non-cumulative
     * capabilities, or {@code EVERYONE} without confirmation). ADR-018 §6.3.3 requires a
     * deterministic fingerprint for those requests too, so the reserved key of a {@code 422} can
     * be replayed. Normalization is identical to the strict variants - only the cumulative and
     * confirmation assertions are skipped - so a valid payload keeps the same fingerprint.
     */
    public static String fingerprintForRejectedRequest(UUID companyId,
                                                       ResourceType resourceType,
                                                       UUID resourceId,
                                                       AclOperationAction action,
                                                       Collection<GrantInput> grants,
                                                       boolean confirmPublicExposure) {
        return sha256(canonicalJsonOfRejectedRequest(companyId, resourceType, resourceId, action, grants,
                confirmPublicExposure));
    }

    public static String canonicalJson(UUID companyId,
                                       ResourceType resourceType,
                                       UUID resourceId,
                                       AclOperationAction action,
                                       Collection<GrantInput> grants,
                                       boolean confirmPublicExposure) {
        return canonicalJsonOf(companyId, resourceType, resourceId, action, grants, confirmPublicExposure, true);
    }

    /** Lenient canonical JSON of a semantically invalid request; see
     * {@link #fingerprintForRejectedRequest(UUID, ResourceType, UUID, AclOperationAction, Collection, boolean)}. */
    public static String canonicalJsonOfRejectedRequest(UUID companyId,
                                                       ResourceType resourceType,
                                                       UUID resourceId,
                                                       AclOperationAction action,
                                                       Collection<GrantInput> grants,
                                                       boolean confirmPublicExposure) {
        return canonicalJsonOf(companyId, resourceType, resourceId, action, grants, confirmPublicExposure, false);
    }

    private static String canonicalJsonOf(UUID companyId,
                                          ResourceType resourceType,
                                          UUID resourceId,
                                          AclOperationAction action,
                                          Collection<GrantInput> grants,
                                          boolean confirmPublicExposure,
                                          boolean strictSemantics) {
        if (companyId == null || resourceType == null || resourceId == null || action == null) {
            throw new IllegalArgumentException("Fingerprint scope is required");
        }
        List<SubjectPayload> subjects = normalize(grants, confirmPublicExposure, strictSemantics);
        StringBuilder json = new StringBuilder(256);
        json.append("{\"action\":\"").append(action.name()).append("\",");
        json.append("\"companyId\":\"").append(companyId).append("\",");
        json.append("\"confirmPublicExposure\":").append(confirmPublicExposure).append(',');
        json.append("\"resourceId\":\"").append(resourceId).append("\",");
        json.append("\"resourceType\":\"").append(resourceType.name()).append("\",");
        json.append("\"subjects\":[");
        for (int i = 0; i < subjects.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendSubject(json, subjects.get(i));
        }
        json.append("]}");
        return json.toString();
    }

    public static String payloadHash(Collection<GrantInput> grants, boolean confirmPublicExposure) {
        return payloadHashOf(grants, confirmPublicExposure, true);
    }

    /** Lenient payload hash of a semantically invalid request; the audit hash never replaces
     * {@code request_fingerprint} for replay. */
    public static String payloadHashForRejectedRequest(Collection<GrantInput> grants,
                                                       boolean confirmPublicExposure) {
        return payloadHashOf(grants, confirmPublicExposure, false);
    }

    private static String payloadHashOf(Collection<GrantInput> grants,
                                        boolean confirmPublicExposure,
                                        boolean strictSemantics) {
        List<SubjectPayload> subjects = normalize(grants, confirmPublicExposure, strictSemantics);
        StringBuilder json = new StringBuilder(128);
        json.append("{\"confirmPublicExposure\":").append(confirmPublicExposure).append(",\"subjects\":[");
        for (int i = 0; i < subjects.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendSubject(json, subjects.get(i));
        }
        json.append("]}");
        return sha256(json.toString());
    }

    private static List<SubjectPayload> normalize(Collection<GrantInput> grants,
                                                  boolean confirmPublicExposure,
                                                  boolean strictSemantics) {
        Map<String, SubjectAccumulator> bySubject = new TreeMap<>();
        boolean everyonePresent = false;
        if (grants != null) {
            for (GrantInput grant : grants) {
                if (grant == null) {
                    throw new IllegalArgumentException("Fingerprint grant is required");
                }
                String subjectType = normalizeSubjectType(grant.subjectType());
                UUID subjectId = normalizeSubjectId(subjectType, grant.subjectId());
                List<Integer> levels = normalizePermissions(grant.permissions(), strictSemantics);
                String key = subjectType + ":" + (subjectId == null ? "" : subjectId);
                SubjectAccumulator accumulator = bySubject.computeIfAbsent(
                        key, ignored -> new SubjectAccumulator(subjectType, subjectId));
                accumulator.levels.addAll(levels);
                everyonePresent |= EVERYONE.equals(subjectType);
            }
        }
        if (strictSemantics && everyonePresent && !confirmPublicExposure) {
            throw new IllegalArgumentException("EVERYONE requires confirmPublicExposure=true");
        }

        List<SubjectPayload> normalized = new ArrayList<>();
        for (SubjectAccumulator accumulator : bySubject.values()) {
            normalized.add(new SubjectPayload(
                    accumulator.subjectType,
                    accumulator.subjectId,
                    List.copyOf(accumulator.levels)));
        }
        normalized.sort(Comparator.comparing(SubjectPayload::sortKey));
        return normalized;
    }

    private static String normalizeSubjectType(String type) {
        if (type == null) {
            throw new IllegalArgumentException("Fingerprint subject type is required");
        }
        return switch (type) {
            case "USER" -> COMPANY_USER;
            case "GROUP" -> ORGANIZATION_GROUP;
            case COMPANY_USER, ORGANIZATION_GROUP, EVERYONE, UNKNOWN -> type;
            default -> throw new IllegalArgumentException("Unsupported fingerprint subject type");
        };
    }

    private static UUID normalizeSubjectId(String subjectType, UUID subjectId) {
        boolean idRequired = COMPANY_USER.equals(subjectType) || ORGANIZATION_GROUP.equals(subjectType);
        if (idRequired != (subjectId != null)) {
            throw new IllegalArgumentException("Fingerprint subject scope is inconsistent");
        }
        return subjectId;
    }

    private static List<Integer> normalizePermissions(Collection<String> permissions, boolean strictSemantics) {
        if (permissions == null || permissions.isEmpty()) {
            if (strictSemantics) {
                throw new IllegalArgumentException("Fingerprint permissions are required");
            }
            // Lenient variant (ADR-018 §6.3.3): a non-canonical payload carries no capability at
            // all, and its REJECTED operation still needs a deterministic fingerprint to reserve
            // the idempotency key. An empty set is the canonical representation of that shape.
            return List.of();
        }
        Set<Integer> levels = new TreeSet<>();
        for (String permission : permissions) {
            if (permission == null) {
                throw new IllegalArgumentException("Fingerprint permission is required");
            }
            levels.add(permissionLevel(permission));
        }
        if (strictSemantics) {
            int maximum = levels.stream().mapToInt(Integer::intValue).max().orElseThrow();
            for (int level = 1; level <= maximum; level++) {
                if (!levels.contains(level)) {
                    throw new IllegalArgumentException(
                            "Fingerprint permissions must be cumulative: READ is required");
                }
            }
        }
        return List.copyOf(levels);
    }

    private static void appendSubject(StringBuilder json, SubjectPayload subject) {
        json.append("{\"permissions\":[");
        for (int i = 0; i < subject.levels.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"').append(levelName(subject.levels.get(i))).append('"');
        }
        json.append("],\"subjectId\":");
        if (subject.subjectId == null) {
            json.append("null");
        } else {
            json.append('"').append(subject.subjectId).append('"');
        }
        json.append(",\"subjectType\":\"").append(subject.subjectType).append("\"}");
    }

    private static int permissionLevel(String permission) {
        return switch (permission) {
            case "READ" -> 1;
            case "WRITE" -> 2;
            case "DELETE" -> 3;
            case "MANAGE" -> 4;
            default -> throw new IllegalArgumentException("Unsupported fingerprint permission");
        };
    }

    private static String levelName(int level) {
        return switch (level) {
            case 1 -> "READ";
            case 2 -> "WRITE";
            case 3 -> "DELETE";
            case 4 -> "MANAGE";
            default -> throw new IllegalArgumentException("Unsupported permission level");
        };
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte item : digest) {
                hex.append(String.format("%02x", item));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private static final class SubjectAccumulator {
        private final String subjectType;
        private final UUID subjectId;
        private final Set<Integer> levels = new TreeSet<>();

        private SubjectAccumulator(String subjectType, UUID subjectId) {
            this.subjectType = subjectType;
            this.subjectId = subjectId;
        }
    }

    private static final class SubjectPayload {
        private final String subjectType;
        private final UUID subjectId;
        private final List<Integer> levels;

        private SubjectPayload(String subjectType, UUID subjectId, List<Integer> levels) {
            this.subjectType = subjectType;
            this.subjectId = subjectId;
            this.levels = levels;
        }

        private String sortKey() {
            return subjectType + ":" + (subjectId == null ? "" : subjectId);
        }
    }
}
