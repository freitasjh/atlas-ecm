package br.com.fusionlf.ecm.organization.api.service;

import java.util.List;
import java.util.UUID;

/**
 * Read-side query for group membership used by the ACL subject resolver
 * (SPEC §4.6 / RN-10). Only groups with {@code status = 'ACTIVE'} count;
 * {@code INACTIVE} and {@code BLOCKED} are ignored.
 */
public interface GroupMembershipQuery {

    List<UUID> findActiveGroupIds(UUID companyUserId);

    boolean isMember(UUID companyUserId, UUID groupId);
}
