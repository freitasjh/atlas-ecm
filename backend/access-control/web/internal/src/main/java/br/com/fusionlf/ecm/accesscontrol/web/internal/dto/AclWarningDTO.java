package br.com.fusionlf.ecm.accesscontrol.web.internal.dto;

import br.com.fusionlf.ecm.accesscontrol.api.domain.PermissionWarning;
import br.com.fusionlf.ecm.accesscontrol.api.domain.SubjectType;

import java.util.List;

/**
 * Structured warning of a successful permission write (ADR-018 §4).
 *
 * <p>Carries the stable machine code and the subject type only. No name, e-mail, path, grant id or
 * any other identifier is exposed, so the warning can never become a PII or cross-tenant leak.</p>
 */
public class AclWarningDTO {

    private String code;
    private SubjectType subjectType;

    public AclWarningDTO() {
    }

    public AclWarningDTO(String code, SubjectType subjectType) {
        this.code = code;
        this.subjectType = subjectType;
    }

    public static AclWarningDTO of(PermissionWarning warning) {
        if (warning == null) {
            return null;
        }
        return new AclWarningDTO(warning.code(), warning.subjectType());
    }

    public static List<AclWarningDTO> of(List<PermissionWarning> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return List.of();
        }
        return warnings.stream().map(AclWarningDTO::of).toList();
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public SubjectType getSubjectType() {
        return subjectType;
    }

    public void setSubjectType(SubjectType subjectType) {
        this.subjectType = subjectType;
    }
}
