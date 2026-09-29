package br.com.fusionlf.ecm.accesscontrol.api.domain;

/**
 * ACL subject kind (RF-SEC-03): USER maps to {@code company_user}, GROUP to
 * {@code organization_group} and EVERYONE is scoped to the tenant.
 */
public enum SubjectType {
    USER,
    GROUP,
    EVERYONE
}
