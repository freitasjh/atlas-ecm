package br.com.fusionlf.ecm.accesscontrol.api.domain;

/**
 * Structured warning returned by a successful permission write. The code is the stable contract
 * consumed by the web layer; no payload, name, path or other PII is carried here.
 */
public record PermissionWarning(String code, SubjectType subjectType) {

    /** Emitted whenever a replace-all result exposes the tenant to every member. */
    public static final String EVERYONE_PUBLIC_EXPOSURE = "EVERYONE_PUBLIC_EXPOSURE";

    public static PermissionWarning everyonePublicExposure() {
        return new PermissionWarning(EVERYONE_PUBLIC_EXPOSURE, SubjectType.EVERYONE);
    }
}
