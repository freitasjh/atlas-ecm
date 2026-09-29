package br.com.fusionlf.ecm.security.impl.web.advice;

import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.GrantNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.IdempotencyKeyReusedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.TooManyRequestsException;
import br.com.fusionlf.ecm.organization.api.exception.GroupAccessDeniedException;
import br.com.fusionlf.ecm.organization.api.exception.GroupCodeExistsException;
import br.com.fusionlf.ecm.organization.api.exception.GroupImmutableFieldException;
import br.com.fusionlf.ecm.organization.api.exception.GroupNotEmptyException;
import br.com.fusionlf.ecm.organization.api.exception.LastAdminException;
import br.com.fusionlf.ecm.organization.api.exception.MemberAlreadyExistsException;
import br.com.fusionlf.ecm.organization.api.exception.MemberInactiveException;
import br.com.fusionlf.ecm.organization.api.exception.SystemGroupImmutableException;
import br.com.fusionlf.ecm.organization.api.exception.TooManyMembersException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    public static class ValidInput {
        @NotBlank(message = "name is required")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @RestController
    @RequestMapping("/test-errors")
    static class StubController {

        @PostMapping("/rate")
        public String rate() {
            throw new TooManyRequestsException("Too many registration attempts", 60);
        }

        @PostMapping("/locked")
        public String locked() {
            throw new AccountLockedException(900);
        }

        @PostMapping("/domain")
        public String domain() {
            throw new DomainException("Document is required");
        }

        @PostMapping("/not-found")
        public String notFound() {
            throw new ObjectNotFoundException("Company not found: x");
        }

        @PostMapping("/validated")
        public String validated(@Valid @RequestBody ValidInput input) {
            return "ok:" + input.getName();
        }

        @PostMapping("/group-code-exists")
        public String groupCodeExists() {
            throw new GroupCodeExistsException("Group code already exists: FINANCEIRO");
        }

        @PostMapping("/group-immutable")
        public String groupImmutable() {
            throw new GroupImmutableFieldException("code and type are immutable");
        }

        @PostMapping("/group-not-empty")
        public String groupNotEmpty() {
            throw new GroupNotEmptyException("Group not empty", 4L);
        }

        @PostMapping("/group-denied")
        public String groupDenied() {
            throw new GroupAccessDeniedException("Missing GROUP_WRITE");
        }

        @PostMapping("/group-last-admin")
        public String groupLastAdmin() {
            throw new LastAdminException("Cannot remove last SYSTEM admin");
        }

        @PostMapping("/group-member-exists")
        public String groupMemberExists() {
            throw new MemberAlreadyExistsException("Already a member");
        }

        @PostMapping("/group-member-inactive")
        public String groupMemberInactive() {
            throw new MemberInactiveException("Membership is not active");
        }

        @PostMapping("/group-system")
        public String groupSystem() {
            throw new SystemGroupImmutableException("SYSTEM group is immutable");
        }

        @PostMapping("/group-too-many")
        public String groupTooMany() {
            throw new TooManyMembersException("Too many members", 501L);
        }

        @PostMapping("/missing-param")
        public String missingParam(@RequestParam("title") String title) {
            return "ok:" + title;
        }

        @PostMapping("/uuid-param")
        public String uuidParam(@RequestParam("parentFolderId") UUID parentFolderId) {
            return "ok:" + parentFolderId;
        }

        @PostMapping("/acl-payload")
        public String aclPayload() {
            throw new AclPayloadException(AclPayloadException.PERMISSIONS_REQUIRED);
        }

        @PostMapping("/acl-semantic")
        public String aclSemantic() {
            throw new AclSemanticException(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED);
        }

        @PostMapping("/acl-idempotency")
        public String aclIdempotency() {
            throw new IdempotencyKeyReusedException();
        }

        @PostMapping("/acl-last-manage")
        public String aclLastManage() {
            throw new LastManageRequiredException();
        }

        @PostMapping("/acl-grant-not-found")
        public String aclGrantNotFound() {
            throw new GrantNotFoundException("Grant of another node 7f9c");
        }

        @PostMapping("/acl-unavailable")
        public String aclUnavailable() {
            throw new BaseException("ACL audit transaction failed on node 7f9c",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());

        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();

        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter();
        converter.setObjectMapper(objectMapper);

        mockMvc = MockMvcBuilders.standaloneSetup(new StubController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .setMessageConverters(converter)
                .build();
    }

    @Test
    void whenTooManyRequests_then429WithRetryAfterHeaderAndBody() throws Exception {
        mockMvc.perform(post("/test-errors/rate"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(jsonPath("$.message").value("Too many registration attempts"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.retryAfterSeconds").value(60));
    }

    @Test
    void whenAccountLocked_then423WithRetryAfterHeaderAndBody() throws Exception {
        mockMvc.perform(post("/test-errors/locked"))
                .andExpect(status().isLocked())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.status").value(423))
                .andExpect(jsonPath("$.retryAfterSeconds").value(900));
    }

    @Test
    void whenDomainException_then400WithMessagePreserved() throws Exception {
        mockMvc.perform(post("/test-errors/domain"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Document is required"))
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void whenNotFound_then404() throws Exception {
        mockMvc.perform(post("/test-errors/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Company not found: x"));
    }

    @Test
    void whenValidationFails_then400WithFieldMessage() throws Exception {
        mockMvc.perform(post("/test-errors/validated")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ValidInput())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    @Test
    void whenGroupCodeExists_then409() throws Exception {
        mockMvc.perform(post("/test-errors/group-code-exists"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void whenGroupImmutableField_then400() throws Exception {
        mockMvc.perform(post("/test-errors/group-immutable"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void whenGroupNotEmpty_then409WithMemberCount() throws Exception {
        mockMvc.perform(post("/test-errors/group-not-empty"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.memberCount").value(4));
    }

    @Test
    void whenGroupDenied_then403() throws Exception {
        mockMvc.perform(post("/test-errors/group-denied"))
                .andExpect(status().isForbidden());
    }

    @Test
    void whenLastAdmin_then409() throws Exception {
        mockMvc.perform(post("/test-errors/group-last-admin"))
                .andExpect(status().isConflict());
    }

    @Test
    void whenMemberExists_then409() throws Exception {
        mockMvc.perform(post("/test-errors/group-member-exists"))
                .andExpect(status().isConflict());
    }

    @Test
    void whenMemberInactive_then422() throws Exception {
        mockMvc.perform(post("/test-errors/group-member-inactive"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void whenSystemGroup_then422() throws Exception {
        mockMvc.perform(post("/test-errors/group-system"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void whenTooManyMembers_then422WithMemberCount() throws Exception {
        mockMvc.perform(post("/test-errors/group-too-many"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.memberCount").value(501));
    }

    @Test
    void whenMissingRequestParam_then400Never500() throws Exception {
        mockMvc.perform(post("/test-errors/missing-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void whenTypeMismatchUuid_then400Never500() throws Exception {
        mockMvc.perform(post("/test-errors/uuid-param").param("parentFolderId", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void whenAclPayload_then400WithMachineCode() throws Exception {
        mockMvc.perform(post("/test-errors/acl-payload"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value(AclPayloadException.PERMISSIONS_REQUIRED))
                .andExpect(jsonPath("$.message").value(AclPayloadException.PERMISSIONS_REQUIRED));
    }

    @Test
    void whenAclSemantic_then422Never406() throws Exception {
        mockMvc.perform(post("/test-errors/acl-semantic"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value(AclSemanticException.EVERYONE_CONFIRMATION_REQUIRED));
    }

    @Test
    void whenIdempotencyReused_then409WithMachineCode() throws Exception {
        mockMvc.perform(post("/test-errors/acl-idempotency"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value(IdempotencyKeyReusedException.CODE));
    }

    @Test
    void whenLastManageRequired_then409WithMachineCode() throws Exception {
        mockMvc.perform(post("/test-errors/acl-last-manage"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("LAST_MANAGE_REQUIRED"));
    }

    @Test
    void whenGrantNotFound_thenAntiOracle404WithoutTheInternalDetail() throws Exception {
        String acl = mockMvc.perform(post("/test-errors/acl-grant-not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Resource not found"))
                .andExpect(jsonPath("$.code").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        String generic = mockMvc.perform(post("/test-errors/not-found"))
                .andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();

        assertThat(acl).as("both 404 bodies must be indistinguishable").isEqualTo(generic.replace(
                "Company not found: x", "Resource not found"));
    }

    @Test
    void whenInfrastructureFails_then503PreservingTheOperationalCode() throws Exception {
        mockMvc.perform(post("/test-errors/acl-unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }
}
