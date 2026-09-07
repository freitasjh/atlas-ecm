package br.com.fusionlf.ecm.registration.web.controller;

import br.com.fusionlf.ecm.commons.api.vo.Document;
import br.com.fusionlf.ecm.commons.api.vo.Email;
import br.com.fusionlf.ecm.company.api.domain.Company;
import br.com.fusionlf.ecm.company.api.domain.CompanyStatus;
import br.com.fusionlf.ecm.company.api.exception.CompanyAlreadyExistsException;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUser;
import br.com.fusionlf.ecm.identity.api.domain.CompanyUserStatus;
import br.com.fusionlf.ecm.identity.api.domain.LoginToken;
import br.com.fusionlf.ecm.identity.api.domain.User;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.identity.api.exception.UserAlreadyExistsException;
import br.com.fusionlf.ecm.registration.api.service.RegistrationResult;
import br.com.fusionlf.ecm.registration.api.service.RegistrationService;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationAdminDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationCompanyDTO;
import br.com.fusionlf.ecm.registration.web.dto.RegistrationRequestDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class RegistrationControllerIT {

    @Mock
    private RegistrationService registrationService;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(new RegistrationController(registrationService))
                .setControllerAdvice(new RegistrationControllerTestAdvice())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();
    }

    private RegistrationRequestDTO validRequest() {
        RegistrationCompanyDTO company = new RegistrationCompanyDTO();
        company.setLegalName("Acme Corporation Ltda");
        company.setTradeName("Acme Corp");
        company.setDocument("52998224725");
        RegistrationAdminDTO admin = new RegistrationAdminDTO();
        admin.setName("Root Admin");
        admin.setEmail("root@acme.example.com");
        admin.setPassword("Secret123");
        RegistrationRequestDTO request = new RegistrationRequestDTO();
        request.setCompany(company);
        request.setAdmin(admin);
        return request;
    }

    private RegistrationResult fakeResult() {
        UUID companyId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID membershipId = UUID.randomUUID();
        Company company = new Company();
        company.setId(companyId);
        company.setLegalName("Acme Corporation Ltda");
        company.setTradeName("Acme Corp");
        company.setDocument(Document.of("52998224725"));
        company.setSlug("acme-corp");
        company.setStatus(CompanyStatus.ACTIVE);
        User user = new User();
        user.setId(userId);
        user.setEmail(Email.of("root@acme.example.com"));
        CompanyUser membership = new CompanyUser();
        membership.setId(membershipId);
        membership.setCompanyId(companyId);
        membership.setUserId(userId);
        membership.setStatus(CompanyUserStatus.ACTIVE);
        LoginToken token = new LoginToken("signed-jwt", "Bearer", 900L, userId, companyId, List.of("COMPANY_ADMIN"));
        return new RegistrationResult(company, userId, membershipId, token);
    }

    @Test
    @DisplayName("POST /internal/registrations -> 201 + Location + JWT")
    void whenRegister_thenReturn201WithLocationAndToken() throws Exception {
        RegistrationResult result = fakeResult();
        doReturn(result).when(registrationService).register(any(Company.class), any(User.class), anyString(), any());

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/internal/registrations/" + result.company().getId()))
                .andExpect(jsonPath("$.company.id").value(result.company().getId().toString()))
                .andExpect(jsonPath("$.company.slug").value("acme-corp"))
                .andExpect(jsonPath("$.company.status").value("ACTIVE"))
                .andExpect(jsonPath("$.userId").value(result.userId().toString()))
                .andExpect(jsonPath("$.companyUserId").value(result.companyUserId().toString()))
                .andExpect(jsonPath("$.accessToken").value("signed-jwt"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.companyId").value(result.company().getId().toString()))
                .andExpect(jsonPath("$.roles[0]").value("COMPANY_ADMIN"));
    }

    @Test
    void whenRegister_withUnknownStatusField_thenIgnoredStill201() throws Exception {
        RegistrationResult result = fakeResult();
        doReturn(result).when(registrationService).register(any(Company.class), any(User.class), anyString(), any());
        String payload = objectMapper.writeValueAsString(validRequest())
                .replace("\"tradeName\":\"Acme Corp\"",
                        "\"tradeName\":\"Acme Corp\",\"status\":\"SUSPENDED\",\"plan\":\"ENTERPRISE\"");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.company.status").value("ACTIVE"));
    }

    @Test
    void whenRegister_thenReturn409_duplicateDocument() throws Exception {
        doThrow(new CompanyAlreadyExistsException("Company with document already exists"))
                .when(registrationService).register(any(Company.class), any(User.class), anyString(), any());

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void whenRegister_thenReturn409_duplicateEmail() throws Exception {
        doThrow(new UserAlreadyExistsException("root@acme.example.com", null))
                .when(registrationService).register(any(Company.class), any(User.class), anyString(), any());

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void whenRegister_thenReturn429_withRetryAfter() throws Exception {
        doThrow(new TooManyRequestsException("Too many registration attempts", 60))
                .when(registrationService).register(any(Company.class), any(User.class), anyString(), any());

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void whenRegister_thenReturn400_legalNameBlank() throws Exception {
        RegistrationRequestDTO request = validRequest();
        request.getCompany().setLegalName("");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void whenRegister_thenReturn400_invalidDocument() throws Exception {
        RegistrationRequestDTO request = validRequest();
        request.getCompany().setDocument("123");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void whenRegister_thenReturn400_shortPassword() throws Exception {
        RegistrationRequestDTO request = validRequest();
        request.getAdmin().setPassword("short");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void whenRegister_thenReturn400_websiteWithoutHttps() throws Exception {
        RegistrationRequestDTO request = validRequest();
        request.getCompany().setWebsite("http://acme.example.com");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenRegister_thenReturn400_slugInvalidPattern() throws Exception {
        RegistrationRequestDTO request = validRequest();
        request.getCompany().setSlug("INVALID_SLUG");

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void whenRegister_withoutAddressTimezoneLocale_thenReturn201WithDefaults() throws Exception {
        RegistrationResult result = fakeResult();
        doReturn(result).when(registrationService).register(any(Company.class), any(User.class), anyString(), any());

        mockMvc.perform(post("/internal/registrations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.company.id").value(result.company().getId().toString()));

        org.mockito.ArgumentCaptor<Company> captor = org.mockito.ArgumentCaptor.forClass(Company.class);
        org.mockito.Mockito.verify(registrationService)
                .register(captor.capture(), any(User.class), anyString(), any());
        Company passed = captor.getValue();
        org.assertj.core.api.Assertions.assertThat(passed.getTimezone()).isEqualTo("America/Sao_Paulo");
        org.assertj.core.api.Assertions.assertThat(passed.getLocale()).isEqualTo("pt_BR");
        org.assertj.core.api.Assertions.assertThat(passed.getSettings()).isNotNull().isEmpty();
    }
}
