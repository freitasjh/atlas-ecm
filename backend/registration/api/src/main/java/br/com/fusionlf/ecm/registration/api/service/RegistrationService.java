package br.com.fusionlf.ecm.registration.api.service;

import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.identity.api.domain.User;

public interface RegistrationService {

    RegistrationResult register(Company company, User admin, String rawPassword, String clientIp) throws BaseException;
}
