package br.com.fusionlf.ecm.audit.api.service;

/**
 * Read-only counts of a data subject's audit trail, consumed by the erasure
 * request/hash in identity (SPEC-002 §6.3/D-C). The two actor counts are
 * informational and MAY overlap; {@code clientIpRows} is DISTINCT over the
 * double predicate and is the only value anchored in the confirmation hash.
 */
public record ErasureCounts(long byActorUserId, long byActorCompanyUserId, long clientIpRows) {
}
