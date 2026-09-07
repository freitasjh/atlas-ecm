package br.com.fusionlf.ecm.registration.api.service;

import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;

import java.util.UUID;

public record RegistrationResult(Company company, UUID userId, UUID companyUserId, LoginToken token) {
}
