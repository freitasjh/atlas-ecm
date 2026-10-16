package br.com.fusionlf.ecm.identity.impl.service;

/**
 * BUG-01 (D-13) / {@code security-standard.md} §3.1.16: the machine-readable reason of a
 * rejected login. The enumeration is what makes "exactly one security event per failure
 * reason" verifiable, and it is also what keeps free text - and therefore any caller input -
 * out of the security log.
 *
 * <p>Extracted to its own file (S-01, B3 review): the project convention is one enum per
 * {@code .java} file. Package-private on purpose - it is only consumed by
 * {@code AuthServiceImpl}, in this same package, so no API surface is added.</p>
 */
enum LoginFailureReason {
    INVALID_CREDENTIALS,
    ACCOUNT_LOCKED,
    RATE_LIMITED,
    MEMBERSHIP_NOT_ACTIVE,
    BLOCKED_GLOBAL
}
