package br.com.fusionlf.ecm.security.impl.web.advice;

import br.com.fusionlf.ecm.accesscontrol.api.exception.AclPayloadException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.AclSemanticException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.GrantNotFoundException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.IdempotencyKeyReusedException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.LastManageRequiredException;
import br.com.fusionlf.ecm.accesscontrol.api.exception.RootImmutableInheritanceException;
import br.com.fusionlf.ecm.commons.api.exceptions.BaseException;
import br.com.fusionlf.ecm.commons.api.exceptions.CodedException;
import br.com.fusionlf.ecm.commons.api.exceptions.DomainException;
import br.com.fusionlf.ecm.commons.api.exceptions.ObjectNotFoundException;
import br.com.fusionlf.ecm.commons.api.exceptions.RootRepairRequiredException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderImmutableException;
import br.com.fusionlf.ecm.document.api.exception.PersonalFolderMoveForbiddenException;
import br.com.fusionlf.ecm.identity.api.exception.AccountLockedException;
import br.com.fusionlf.ecm.identity.api.exception.UserInactiveException;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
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

    /**
     * Contrato local que <b>estende</b> {@link CodedException} para os dublês deste teste.
     *
     * <p>Motivo: {@code security/impl} nao depende de {@code metadata/api} (§1.2) e as 4 excecoes
     * de dominio com {@code code} vivem la (ou em {@code document/api}, cuja assinatura carrega o
     * tipo {@code FieldViolation} daquele modulo). Declarar o dublê por esta interface mantem o gate
     * de BE-26 contando <b>4</b> declaracoes de producao de {@code CodedException}.</p>
     */
    interface TestCodedException extends CodedException {
    }

    /** Dublê com extras: prova que {@code code} e as chaves declaradas entram no corpo. */
    static class CodedStubException extends BaseException implements TestCodedException {

        private final String code;
        private final Map<String, Object> extraBody;

        CodedStubException(String code, HttpStatus status, Map<String, Object> extraBody) {
            super(code, status);
            this.code = code;
            this.extraBody = extraBody;
        }

        @Override
        public String code() {
            return code;
        }

        @Override
        public Map<String, Object> extraBody() {
            return extraBody;
        }
    }

    /** {@code extraBody()} na forma default: so {@code code} e acrescentado, sem chave extra vazia. */
    static class CodedDefaultBodyStubException extends BaseException implements TestCodedException {

        private final String code;

        CodedDefaultBodyStubException(String code) {
            super(code, HttpStatus.CONFLICT);
            this.code = code;
        }

        @Override
        public String code() {
            return code;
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

        @PostMapping("/root-repair-manage-missing")
        public String rootRepairManageMissing() {
            throw new RootRepairRequiredException("root has no valid MANAGE grant",
                    RootRepairRequiredException.Reason.ROOT_MANAGE_MISSING);
        }

        @PostMapping("/root-repair-inheritance-open")
        public String rootRepairInheritanceOpen() {
            throw new RootRepairRequiredException("root inheritance must be closed",
                    RootRepairRequiredException.Reason.ROOT_INHERITANCE_OPEN);
        }

        @PostMapping("/root-inheritance-immutable")
        public String rootInheritanceImmutable() {
            throw new RootImmutableInheritanceException();
        }

        @PostMapping("/personal-folder-immutable")
        public String personalFolderImmutable() {
            throw new PersonalFolderImmutableException();
        }

        @PostMapping("/personal-folder-move-forbidden")
        public String personalFolderMoveForbidden() {
            throw new PersonalFolderMoveForbiddenException();
        }

        @PostMapping("/coded-with-extras")
        public String codedWithExtras() {
            throw new CodedStubException("METADATA_INVALID", HttpStatus.NOT_ACCEPTABLE, Map.of("violations",
                    List.of(Map.of("campo", "CPF", "motivo", "REQUIRED_MISSING"))));
        }

        @PostMapping("/coded-without-extras")
        public String codedWithoutExtras() {
            throw new CodedDefaultBodyStubException("LOOKUP_TARGET_IN_USE");
        }

        @PostMapping("/user-inactive")
        public String userInactive() {
            throw new UserInactiveException();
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

    /**
     * The stable error contract of the root family
     * ({@code acl-root-everyone-permissao-perdida}). The 503 keeps its message and status
     * <b>byte-identical</b> - a broken tenant in production and the support grep depend on the
     * sentence - and gains two machine fields beside them, so a client can branch on the CAUSE
     * instead of parsing prose.
     */
    @Test
    void whenRootRepairRequired_then503WithCodeAndReasonAndUnchangedMessage() throws Exception {
        mockMvc.perform(post("/test-errors/root-repair-manage-missing"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ROOT_REPAIR_REQUIRED"))
                .andExpect(jsonPath("$.reason").value("ROOT_MANAGE_MISSING"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value(
                        "ROOT_REPAIR_REQUIRED: root has no valid MANAGE grant; "
                                + "authorized human repair and audit are required"));
    }

    @Test
    void whenRootRepairInheritanceOpen_then503WithItsOwnReason() throws Exception {
        mockMvc.perform(post("/test-errors/root-repair-inheritance-open"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ROOT_REPAIR_REQUIRED"))
                .andExpect(jsonPath("$.reason").value("ROOT_INHERITANCE_OPEN"))
                .andExpect(jsonPath("$.status").value(503));
    }

    /**
     * The negative half, and the reason the reason lives in a field: a 503 that is NOT a root
     * repair must not borrow the family. Dressing every infrastructure failure up as a root
     * problem is what sends support looking at provisioning when the database is simply down.
     */
    @Test
    void whenGenericServiceUnavailable_thenNoRootCodeAndNoReason() throws Exception {
        String body = mockMvc.perform(post("/test-errors/acl-unavailable"))
                .andExpect(status().isServiceUnavailable())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).contains("ACL audit transaction failed");
        assertThat(body).doesNotContain("ROOT_REPAIR_REQUIRED");
        assertThat(body).doesNotContain("\"reason\"");
    }

    @Test
    void whenRootInheritanceReopened_then422RootImmutable() throws Exception {
        mockMvc.perform(post("/test-errors/root-inheritance-immutable"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ROOT_IMMUTABLE"))
                .andExpect(jsonPath("$.status").value(422));
    }

    /**
     * A1 (RF-07 / C5): the personal folder's immutability refusal is machine coded, in parity with
     * the access-control refusals. The frontend branches on the exact {@code code}, so a
     * {@code 422} that only carried the message would force string parsing.
     */
    @Test
    void whenPersonalFolderImmutable_then422WithMachineCode() throws Exception {
        mockMvc.perform(post("/test-errors/personal-folder-immutable"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_IMMUTABLE"))
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_IMMUTABLE"));
    }

    @Test
    void whenPersonalFolderMoveForbidden_then422WithMachineCode() throws Exception {
        mockMvc.perform(post("/test-errors/personal-folder-move-forbidden"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.code").value("PERSONAL_FOLDER_MOVE_FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("PERSONAL_FOLDER_MOVE_FORBIDDEN"));
    }

    /**
     * BE-26 (SPEC §3.8 / {@code C2}): o ramo unico de {@code CodedException} acrescenta {@code code}
     * e as chaves extras que a excecao declarar, servindo os 4 codigos do ciclo de metadados sem que
     * o handler conheca nenhuma excecao de {@code metadata} (dependencia proibida por §1.2).
     */
    @Test
    void whenCodedException_thenAddsCodeAndExtraBody() throws Exception {
        mockMvc.perform(post("/test-errors/coded-with-extras"))
                .andExpect(status().isNotAcceptable())
                .andExpect(jsonPath("$.message").value("METADATA_INVALID"))
                .andExpect(jsonPath("$.status").value(406))
                .andExpect(jsonPath("$.code").value("METADATA_INVALID"))
                .andExpect(jsonPath("$.violations[0].campo").value("CPF"))
                .andExpect(jsonPath("$.violations[0].motivo").value("REQUIRED_MISSING"));
    }

    /**
     * Edge case de SPEC §3.8: {@code extraBody()} default ({@code Map.of()}) acrescenta apenas
     * {@code code} — nenhuma chave extra vazia entra no corpo.
     */
    @Test
    void whenCodedExceptionWithDefaultExtraBody_thenOnlyCodeAdded() throws Exception {
        mockMvc.perform(post("/test-errors/coded-without-extras"))
                .andExpect(status().isConflict())
                .andExpect(content().json(
                        "{\"message\":\"LOOKUP_TARGET_IN_USE\",\"status\":409,\"code\":\"LOOKUP_TARGET_IN_USE\"}",
                        true));
    }

    /**
     * Nao-regressao do {@code CountedConflict}: o ramo novo e <b>aditivo e posterior</b> aos tres
     * {@code instanceof} existentes, entao o payload desta familia continua identico — com a chave
     * de contagem e <b>sem</b> {@code code}.
     */
    @Test
    void whenCountedConflict_thenPayloadUnchanged() throws Exception {
        mockMvc.perform(post("/test-errors/group-not-empty"))
                .andExpect(status().isConflict())
                .andExpect(content().json(
                        "{\"message\":\"Group not empty\",\"status\":409,\"memberCount\":4}", true));
    }

    @Test
    void whenUserInactive_thenForbiddenWithItsOwnCode() throws Exception {
        mockMvc.perform(post("/test-errors/user-inactive"))
                .andExpect(status().isForbidden())
                .andExpect(content().json(
                        "{\"message\":\"USER_INACTIVE: membership is not active\",\"status\":403,"
                                + "\"code\":\"USER_INACTIVE\"}", true));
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
