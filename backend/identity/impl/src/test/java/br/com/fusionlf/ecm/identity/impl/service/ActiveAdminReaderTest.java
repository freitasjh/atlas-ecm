package br.com.fusionlf.ecm.identity.impl.service;

import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.UserStatus;
import br.com.fusionlf.ecm.identity.api.service.ActiveAdminReader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ActiveAdminReaderTest {

    @Test
    @DisplayName("whenMatches_withActiveMembershipActiveUserAndAdminRole_thenTrue")
    void whenMatches_withActiveMembershipActiveUserAndAdminRole_thenTrue() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE,
                List.of("COMPANY_ADMIN"))).isTrue();
    }

    @Test
    @DisplayName("whenMatches_withBlockedGlobalUser_thenFalseS02")
    void whenMatches_withBlockedGlobalUser_thenFalseS02() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.BLOCKED_GLOBAL,
                List.of("COMPANY_ADMIN"))).isFalse();
    }

    @Test
    @DisplayName("whenMatches_withInvitedUser_thenFalseS03")
    void whenMatches_withInvitedUser_thenFalseS03() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.INVITED,
                List.of("COMPANY_ADMIN"))).isFalse();
    }

    @Test
    @DisplayName("whenMatches_withSuspendedMembership_thenFalseS07")
    void whenMatches_withSuspendedMembership_thenFalseS07() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.SUSPENDED, UserStatus.ACTIVE,
                List.of("COMPANY_ADMIN"))).isFalse();
    }

    @Test
    @DisplayName("whenMatches_withNonAdminRole_thenFalse")
    void whenMatches_withNonAdminRole_thenFalse() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE,
                List.of("COMPANY_MEMBER"))).isFalse();
    }

    @Test
    @DisplayName("whenMatches_withPaddedAdminCode_thenTrueTrim")
    void whenMatches_withPaddedAdminCode_thenTrueTrim() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE,
                List.of("  COMPANY_ADMIN  "))).isTrue();
    }

    @Test
    @DisplayName("whenMatches_withLowercaseAdminCode_thenFalseCaseExact")
    void whenMatches_withLowercaseAdminCode_thenFalseCaseExact() {
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE,
                List.of("company_admin"))).isFalse();
    }

    @Test
    @DisplayName("whenMatches_withNulls_thenFalse")
    void whenMatches_withNulls_thenFalse() {
        assertThat(ActiveAdminReader.matches(null, UserStatus.ACTIVE, List.of("COMPANY_ADMIN"))).isFalse();
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, null, List.of("COMPANY_ADMIN"))).isFalse();
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE, null)).isFalse();
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE, List.of())).isFalse();
        assertThat(ActiveAdminReader.matches(CompanyUserStatus.ACTIVE, UserStatus.ACTIVE,
                java.util.Collections.singletonList(null))).isFalse();
    }
}
