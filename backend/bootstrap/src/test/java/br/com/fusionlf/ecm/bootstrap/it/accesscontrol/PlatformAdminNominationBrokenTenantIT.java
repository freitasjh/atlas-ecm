package br.com.fusionlf.ecm.bootstrap.it.accesscontrol;

import br.com.fusionlf.ecm.bootstrap.it.AbstractIT;
import br.com.fusionlf.ecm.identity.impl.infra.security.RateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Portão de pré-condição do ciclo {@code acl-root-admin-carrier-invariant} (P0, filho de
 * {@code acl-secure-by-default}) — <b>prova por execução</b> de uma única pergunta:
 *
 * <blockquote>Um {@code PLATFORM_ADMIN} consegue nomear um administrador num tenant que
 * <b>não tem nenhum administrador ativo</b>?</blockquote>
 *
 * <p><b>Resposta:</b> <b>PARCIAL</b> — a nomeação existe e responde {@code 201}, mas
 * <b>não recupera o tenant</b> sozinha; e a nomeação direta (que recupera) exige uma
 * pré-condição que o tenant quebrado não tem.</p>
 *
 * <p><b>O porquê do cenário.</b> O portador de {@code MANAGE} da pasta raiz é exatamente o
 * conjunto de admins S1-ativos ({@code RootGrantSeederImpl} dá {@code level=4} direto a
 * {@code COMPANY_ADMIN} com {@code u.status='ACTIVE'} e não semeia {@code EVERYONE}). Se o
 * último admin for bloqueado globalmente, o tenant fica sem portador válido e todo endpoint
 * de conteúdo responde {@code 503 ROOT_REPAIR_REQUIRED}. A recuperação depende inteiramente
 * de um {@code PLATFORM_ADMIN} conseguir nomear um novo admin.</p>
 *
 * <p><b>Prova de que o tenant está REALMENTE quebrado</b> — não por leitura de código, e não
 * por um grant do ex-admin que ainda contasse: {@link #whenBrokenTenant_thenReaderAnswers503AndRootHasNoValidCarrier()}
 * roda o predicado <b>idêntico</b> ao de {@code RootAccessStateReaderImpl.VALID_MANAGE_QUERY}
 * por JDBC e afirma zero portadores válidos, <b>com a linha do grant dormente do ex-admin
 * presente na raiz</b> (é o estado que a cascata do PO produz, já que ela preserva o grant).
 * Só depois disso a nomeação é tentada.</p>
 *
 * <p><b>Tokens.</b> Todos os actors recebem token de <b>login real</b>
 * ({@code POST /internal/auth/login} sobre linhas semeadas com BCrypt de seed), nunca um token
 * forjado com roles. Isso é mais forte que o {@code TestAuthHelper} do {@link AbstractIT}, que
 * assina JWT real mas com claims de role declarativas.</p>
 *
 * <p>Escopo desta classe: <b>somente verificação</b>. Nenhuma cascata, nenhuma migration,
 * nenhuma mudança de {@code PermissionCatalog}.</p>
 */
class PlatformAdminNominationBrokenTenantIT extends AbstractIT {

    /** BCrypt(strength 10) de {@code Atlas@123} — mesmo segredo do seed {@code V20260906001}. */
    private static final String ATLAS_PASSWORD_HASH =
            "$2b$10$bCynmjnEWturiS3gNQsD2OM4ZmgSW.9.kin6A0MpS9JUfueee5h42";
    private static final String ATLAS_PASSWORD = "Atlas@123";

    // ── Tenant A: quebrado, platform admin é FORA (sem membership) ──────────────────────
    private static final UUID TENANT_OUTSIDE = UUID.fromString("e1000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_OUTSIDE_ROOT = UUID.fromString("e1000000-0000-4000-8000-0000000000f1");
    private static final UUID TENANT_OUTSIDE_EX_ADMIN_USER = UUID.fromString("e1000000-0000-4000-8000-0000000000a1");
    private static final UUID TENANT_OUTSIDE_EX_ADMIN = UUID.fromString("e1000000-0000-4000-8000-0000000000c1");
    private static final UUID TENANT_OUTSIDE_PROBE_USER = UUID.fromString("e1000000-0000-4000-8000-0000000000a2");
    private static final UUID TENANT_OUTSIDE_PROBE = UUID.fromString("e1000000-0000-4000-8000-0000000000c2");

    // ── Tenant B: quebrado, platform admin é MEMBRO ACTIVE (não-admin) ────────────────────
    private static final UUID TENANT_INSIDE = UUID.fromString("e2000000-0000-4000-8000-000000000001");
    private static final UUID TENANT_INSIDE_ROOT = UUID.fromString("e2000000-0000-4000-8000-0000000000f1");
    private static final UUID TENANT_INSIDE_EX_ADMIN_USER = UUID.fromString("e2000000-0000-4000-8000-0000000000a1");
    private static final UUID TENANT_INSIDE_EX_ADMIN = UUID.fromString("e2000000-0000-4000-8000-0000000000c1");
    private static final UUID TENANT_INSIDE_PLATFORM_MEMBER = UUID.fromString("e2000000-0000-4000-8000-0000000000c2");

    /** Empresa interna da plataforma (âncora do {@code PLATFORM_ADMIN}, {@code V20260906001}). */
    private static final UUID PLATFORM_COMPANY = UUID.fromString("e3000000-0000-4000-8000-000000000001");
    private static final UUID PLATFORM_ADMIN_USER = UUID.fromString("e3000000-0000-4000-8000-0000000000a1");
    private static final UUID PLATFORM_ADMIN_MEMBERSHIP = UUID.fromString("e3000000-0000-4000-8000-0000000000c1");

    /**
     * O contexto de IT nao expoe um {@code ObjectMapper} como bean (o {@code MockMvc} da
     * aplicacao usa o proprio). O leitor de JSON do teste e local, e so le a resposta.
     */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /** MockMvc reporta este {@code clientIp}; a chave do bucket de login e prefixada com "login:". */
    private static final String MOCK_CLIENT_IP = "127.0.0.1";
    private static final String LOGIN_IP_BUCKET = "login:" + MOCK_CLIENT_IP;
    /** O accept rate-limita por hash do token de convite; o caso GATE-4 usa um token fixo. */
    private static final String ACCEPT_TOKEN_BUCKET = sha256HexStatic(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");

    @org.springframework.beans.factory.annotation.Autowired
    private RateLimiter rateLimiter;

    @BeforeEach
    void seedBrokenTenants() {
        resetDatabase();
        // O login real passa pelo RateLimiter real (10/min). A chave do bucket de login e
        // "login:" + clientIp (AuthServiceImpl.login), e o do accept e o hash do token. Cada
        // caso faz logins suficientes para estourar a janela, entao os buckets sao zerados por
        // caso — nao por skip, nao por direto ao service.
        rateLimiter.resetIp(LOGIN_IP_BUCKET);
        rateLimiter.resetIp("login:" + MOCK_CLIENT_IP);
        rateLimiter.resetToken(ACCEPT_TOKEN_BUCKET);
        seedRoles();
        seedPlatformCompanyWithRealAdmin();
        seedBrokenTenant(TENANT_OUTSIDE, TENANT_OUTSIDE_ROOT, TENANT_OUTSIDE_EX_ADMIN_USER,
                TENANT_OUTSIDE_EX_ADMIN, "outside", "tenant-quebrado-gate-outside", "99887766501");
        seedActiveProbeMember(TENANT_OUTSIDE, TENANT_OUTSIDE_PROBE_USER, TENANT_OUTSIDE_PROBE,
                "outside", "COMPANY_MEMBER");
        seedBrokenTenant(TENANT_INSIDE, TENANT_INSIDE_ROOT, TENANT_INSIDE_EX_ADMIN_USER,
                TENANT_INSIDE_EX_ADMIN, "inside", "tenant-quebrado-gate-inside", "99887766502");
        seedActivePlatformMemberInside(TENANT_INSIDE, TENANT_INSIDE_PLATFORM_MEMBER);
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // 1. PROVA DE QUE O TENANT ESTÁ REALMENTE QUEBRADO (antes de qualquer nomeação)
    // ═════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("GATE-1: tenant sem admin ativo -> 0 portadores válidos na raiz e leitor 503 ROOT_MANAGE_MISSING")
    void whenBrokenTenant_thenReaderAnswers503AndRootHasNoValidCarrier() throws Exception {
        // O grant DORMENTE do ex-admin está presente na raiz — é o estado que a cascata do PO
        // produz (ela preserva role link e grant). Ele NÃO pode contar como portador válido,
        // senão o gate de prontidão não dispararia e o teste passaria pelo motivo errado.
        assertThat(rootGrantRowCount(TENANT_OUTSIDE))
                .as("o grant dormente do ex-admin deve EXISTIR na raiz (cascata preserva)")
                .isPositive();
        assertThat(everyoneGrantRowCount(TENANT_OUTSIDE))
                .as("o seeder não semeia EVERYONE")
                .isZero();
        assertThat(validRootCarrierCount(TENANT_OUTSIDE))
                .as("portadores VÁLIDOS (predicado do RootAccessStateReader) -> 0")
                .isZero();
        assertThat(activeAdminCount(TENANT_OUTSIDE))
                .as("countActiveAdmins -> 0")
                .isZero();
        assertThat(rootInherits(TENANT_OUTSIDE_ROOT)).as("raiz fechada (inherit=false)").isFalse();

        String probe = login(TENANT_OUTSIDE_PROBE_USER, ATLAS_PASSWORD, TENANT_OUTSIDE);
        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization", probe))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("ROOT_REPAIR_REQUIRED"))
                .andExpect(jsonPath("$.reason").value("ROOT_MANAGE_MISSING"));
        mockMvc.perform(get("/internal/documents/filter").header("Authorization", probe))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reason").value("ROOT_MANAGE_MISSING"));

        assertThat(exAdminState(TENANT_OUTSIDE_EX_ADMIN))
                .as("ex-admin: membership SUSPENDED + app_user BLOCKED_GLOBAL")
                .isEqualTo("SUSPENDED / BLOCKED_GLOBAL");
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // 2. A NOMEÇÃO EXISTE — invite cross-tenant responde 201 (PLATFORM_ADMIN tem USER_INVITE)
    // ═════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("GATE-2: PLATFORM_ADMIN convida o primeiro COMPANY_ADMIN do tenant quebrado -> 201, role link escrito")
    void whenPlatformAdminInvitesFirstAdminOfBrokenTenant_thenMembershipIsCreated() throws Exception {
        assertThat(validRootCarrierCount(TENANT_OUTSIDE)).isZero();

        String platformScoped = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, PLATFORM_COMPANY);
        MvcResult result = mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", platformScoped)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(TENANT_OUTSIDE, "novo.admin@broken.local")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.companyId").value(TENANT_OUTSIDE.toString()))
                .andExpect(jsonPath("$.status").value("PENDING_INVITE"))
                .andReturn();

        // A nomeação é real: role link COMPANY_ADMIN gravado na membership criada.
        UUID invited = UUID.fromString(readJson(result).get("id").asText());
        assertThat(roleCodesOf(invited)).containsExactly("COMPANY_ADMIN");

        // ...e o token bruto NÃO viaja na resposta (decisão de segurança: o IT de
        // CompanyRootProvisioningIT TC-11 já registra isso). Sem e-mail no projeto,
        // o convidado não tem como recibir o token por outro canal.
        JsonNode body = readJson(result);
        assertThat(body.has("token") || body.has("rawToken") || body.has("inviteToken"))
                .as("a resposta do invite não carrega o token bruto")
                .isFalse();
        assertThat(rawInviteTokenExistsAnywhere())
                .as("não existe reenvio/consulta de token: só o SHA-256 é persistido")
                .isFalse();
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // 3. …MAS A NOMEAÇÃO POR CONVITE NÃO RECUPERA O TENANT
    // ═════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("GATE-3: após o invite a tenant SEGUE quebrada — 0 admins ativos, leitor ainda 503")
    void whenInviteCreatedButNotAccepted_thenTenantStaysBroken() throws Exception {
        String platformScoped = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, PLATFORM_COMPANY);
        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", platformScoped)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(TENANT_OUTSIDE, "novo.admin@broken.local")))
                .andExpect(status().isCreated());

        assertThat(activeAdminCount(TENANT_OUTSIDE))
                .as("a membership está PENDING_INVITE -> countActiveAdmins continua 0")
                .isZero();
        assertThat(validRootCarrierCount(TENANT_OUTSIDE))
                .as("nenhum portador válido: nenhum grant semeado")
                .isZero();
        assertThat(rootBootstrapEventCount())
                .as("TenantAdminAssigned NÃO é publicado no invite (helper exige ACTIVE)")
                .isZero();

        String probe = login(TENANT_OUTSIDE_PROBE_USER, ATLAS_PASSWORD, TENANT_OUTSIDE);
        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization", probe))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.reason").value("ROOT_MANAGE_MISSING"));
    }

    /**
     * O accept é o que fecha a recuperação (o grant de raiz só nasce no
     * {@code accept}, via {@code TenantAdminAssigned}) — e ele exige o token bruto, que o
     * sistema nunca entrega. Este caso registra o lado positivo do mesmo caminho: quando o
     * token chega ao convidado (aqui por um canal externo, sem qualquer passo de
     * {@code seedRoot} manual), a tenant recupera e o grant acompanha.
     */
    @Test
    @DisplayName("GATE-4: com o token em mãos, accept → TenantAdminAssigned → grant de raiz → leitor 200")
    void whenInviteeAcceptsWithToken_thenRootGrantAppearsAndReaderRecovers() throws Exception {
        String platformScoped = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, PLATFORM_COMPANY);
        MvcResult invite = mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", platformScoped)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(TENANT_OUTSIDE, "novo.admin@broken.local")))
                .andExpect(status().isCreated())
                .andReturn();
        UUID invited = UUID.fromString(readJson(invite).get("id").asText());
        UUID invitedUser = jdbcTemplate.queryForObject(
                "SELECT user_id FROM company_user WHERE id = ?", UUID.class, invited);

        // Canal externo: o segredo chega ao convidado. Nenhum passo de seedRoot no teste.
        String rawToken = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        jdbcTemplate.update("UPDATE company_user SET invite_token_hash = ?, invite_expires_at = ? "
                        + "WHERE id = ?",
                sha256Hex(rawToken), java.sql.Timestamp.valueOf("2099-01-02 03:04:05"), invited);

        assertThat(validRootCarrierCount(TENANT_OUTSIDE)).isZero();

        mockMvc.perform(post("/internal/company-users/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + rawToken + "\",\"password\":\"Novo@Admin9\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(activeAdminCount(TENANT_OUTSIDE)).isOne();
        assertThat(validRootCarrierCount(TENANT_OUTSIDE))
                .as("o grant de raiz do novo admin foi semeado pelo listener")
                .isOne();
        assertThat(rootBootstrapEventCount())
                .as("o listener consumiu TenantAdminAssigned exatamente uma vez")
                .isOne();
        assertThat(levelFourGrantOf(invited))
                .as("grant level=4 direto no novo admin, origem ROOT_SEEDER")
                .isTrue();

        // O grant dormente do ex-admin NÃO foi apagado (a cascata preserva; grant é adormecido
        // pelo status, não removido) — e o leitor o ignora porque o ex-admin está SUSPENDED.
        assertThat(rootGrantRowCount(TENANT_OUTSIDE)).isEqualTo(2);
        assertThat(exAdminState(TENANT_OUTSIDE_EX_ADMIN)).isEqualTo("SUSPENDED / BLOCKED_GLOBAL");

        // O tenant responde: o novo admin sobe com senha nova e lê conteúdo.
        String adminToken = login(invitedUser, "Novo@Admin9", TENANT_OUTSIDE);
        mockMvc.perform(get("/internal/folders/tree").param("depth", "1")
                        .header("Authorization", adminToken))
                .andExpect(status().isOk());
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // 4. A NOMEAÇÃO DIRETA RECUPERA — MAS SÓ COM MEMBERSHIP ACTIVE NO TENANT QUEBRADO
    // ═════════════════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("GATE-5: PLATFORM_ADMIN com membership ACTIVE no tenant quebrado nomeia admin direto -> 201 e leitor 200")
    void whenPlatformAdminIsActiveMemberOfBrokenTenant_thenDirectNominationRecoversTenant() throws Exception {
        assertThat(validRootCarrierCount(TENANT_INSIDE)).isZero();

        String platformInsideTenant = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, TENANT_INSIDE);

        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", platformInsideTenant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Novo Admin Broken 2\","
                                + "\"email\":\"novo.admin@broken2.local\","
                                + "\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.companyId").value(TENANT_INSIDE.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        assertThat(activeAdminCount(TENANT_INSIDE)).isOne();
        assertThat(validRootCarrierCount(TENANT_INSIDE))
                .as("grant de raiz semeado pelo listener no cenário QUEBRADO (não no saudável)")
                .isOne();
        assertThat(rootBootstrapEventCount()).isOne();
    }

    /**
     * A mesma nomeação direta, sem membership no tenant, é recusada. É este o bloqueio que
     * decide o portão: o {@code PLATFORM_ADMIN} "de fora" (o caso normal, e o caso da cascata
     * do PO) não tem o que usar.
     */
    @Test
    @DisplayName("GATE-6: PLATFORM_ADMIN sem membership no tenant quebrado -> nomeação direta 404 (sem escopo de tenant)")
    void whenPlatformAdminHasNoMembershipInBrokenTenant_thenDirectNominationIs404() throws Exception {
        String platformScopedElsewhere = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, PLATFORM_COMPANY);
        String platformGlobal = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, null);

        // Sem company_id no token -> @TenantScoped responde o 404 uniforme.
        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", platformGlobal)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nomado Fora\",\"email\":\"x1@broken.local\",\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // Com company_id de OUTRO tenant -> o tenant é sempre o do contexto; a nomeação
        // acontece lá, nunca no tenant quebrado (e companyId explícito é recusado).
        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", platformScopedElsewhere)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":\"" + TENANT_OUTSIDE + "\",\"name\":\"Nomado Fora 2\","
                                + "\"email\":\"x2@broken.local\",\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(
                        "companyId must not be provided explicitly; tenant is resolved from context"));

        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", platformScopedElsewhere)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Nomado No Contexto\",\"email\":\"x3@broken.local\",\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isCreated());
        assertThat(activeAdminCount(PLATFORM_COMPANY))
                .as("a nomeação foi para o tenant do contexto, não para o quebrado")
                .isPositive();
        assertThat(validRootCarrierCount(TENANT_OUTSIDE))
                .as("o tenant quebrado segue sem portador válido")
                .isZero();
    }

    /** Nenhum outro actor do tenant quebrado consegue se auto-nomear admin. */
    @Test
    @DisplayName("GATE-7: membro ACTIVE do tenant quebrado não se promove, não cria admin, não convida admin")
    void whenActiveMemberOfBrokenTenant_thenSelfPromotionAndNominationAreRefused() throws Exception {
        String probe = login(TENANT_OUTSIDE_PROBE_USER, ATLAS_PASSWORD, TENANT_OUTSIDE);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/internal/company-users/" + TENANT_OUTSIDE_PROBE)
                        .header("Authorization", probe)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/internal/company-users")
                        .header("Authorization", probe)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Auto Nomeado\",\"email\":\"y@broken.local\",\"roleIds\":[\"COMPANY_ADMIN\"]}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", probe)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBody(TENANT_OUTSIDE, "z@broken.local")))
                .andExpect(status().isForbidden());

        assertThat(activeAdminCount(TENANT_OUTSIDE)).isZero();
        assertThat(validRootCarrierCount(TENANT_OUTSIDE)).isZero();
    }

    /** O convite cross-tenant só é para o primeiro admin, e só para o role inteiro. */
    @Test
    @DisplayName("GATE-8: invite cross-tenant só com COMPANY_ADMIN puro — member ou mixto -> 404")
    void whenCrossTenantInviteIsNotPureCompanyAdmin_then404() throws Exception {
        String platformScoped = login(PLATFORM_ADMIN_USER, ATLAS_PASSWORD, PLATFORM_COMPANY);

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", platformScoped)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBodyWithRoles(TENANT_OUTSIDE, "mi@broken.local",
                                "\"COMPANY_MEMBER\"")))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/internal/company-users/invite")
                        .header("Authorization", platformScoped)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteBodyWithRoles(TENANT_OUTSIDE, "mist@broken.local",
                                "\"COMPANY_ADMIN\",\"COMPANY_MEMBER\"")))
                .andExpect(status().isNotFound());

        assertThat(membershipCount(TENANT_OUTSIDE))
                .as("nenhuma membership criada pelos convites recusados")
                .isEqualTo(2);
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // ASSERÇÕES DE BANCO — leem o estado, nunca o corpo da resposta
    // ═════════════════════════════════════════════════════════════════════════════════════

    /**
     * O predicado do {@code RootAccessStateReaderImpl.VALID_MANAGE_QUERY}, verbatim. Se o
     * leitor mudar, esta prova mente junto com ele — por isso o IT também afirma o 503 pelo
     * HTTP, que é o contrato observável.
     */
    private int validRootCarrierCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM node_grant g
                JOIN folders f ON f.id = g.resource_id AND f.company_id = g.company_id
                              AND f.code = 'ROOT'
                LEFT JOIN company_user cu ON cu.id = g.subject_user_id AND cu.company_id = g.company_id
                LEFT JOIN app_user u ON u.id = cu.user_id
                LEFT JOIN organization_group og ON og.id = g.subject_group_id AND og.company_id = g.company_id
                WHERE g.company_id = ?
                  AND f.company_id = ?
                  AND g.resource_type = 'FOLDER'
                  AND g.level = 4
                  AND g.subject_everyone = FALSE
                  AND ((g.subject_user_id IS NOT NULL AND g.subject_group_id IS NULL
                        AND cu.status = 'ACTIVE' AND u.status = 'ACTIVE')
                       OR (g.subject_user_id IS NULL AND g.subject_group_id IS NOT NULL
                           AND og.status = 'ACTIVE'))
                """, Integer.class, companyId, companyId);
        return count == null ? 0 : count;
    }

    private int rootGrantRowCount(UUID companyId) {
        // scoped to the ROOT: ADR-022 rev.3 adds the personal folder's own owner grant, which is not
        // a root carrier.
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant ng JOIN folders f ON f.id = ng.resource_id "
                        + "AND f.company_id = ng.company_id "
                        + "WHERE ng.company_id = ? AND ng.resource_type = 'FOLDER' "
                        + "AND ng.level = 4 AND ng.subject_everyone = FALSE AND f.code = 'ROOT'",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private int everyoneGrantRowCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE company_id = ? AND subject_everyone = TRUE",
                Integer.class, companyId);
        return count == null ? 0 : count;
    }

    private long activeAdminCount(UUID companyId) {
        Long count = jdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT cu.id) FROM company_user cu
                JOIN app_user u ON u.id = cu.user_id
                JOIN company_user_role cur ON cur.company_user_id = cu.id
                JOIN role r ON r.id = cur.role_id
                WHERE cu.company_id = ? AND cu.status = 'ACTIVE'
                  AND u.status = 'ACTIVE' AND r.code = 'COMPANY_ADMIN'
                """, Long.class, companyId);
        return count == null ? 0L : count;
    }

    private int rootBootstrapEventCount() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer = 'acl-root-bootstrap'",
                Integer.class);
        return count == null ? 0 : count;
    }

    private boolean levelFourGrantOf(UUID companyUserId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM node_grant WHERE subject_user_id = ? AND level = 4 "
                        + "AND grant_origin = 'ROOT_SEEDER' AND subject_everyone = FALSE",
                Integer.class, companyUserId);
        return count != null && count == 1;
    }

    private boolean rootInherits(UUID rootId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT inherit_permissions FROM folders WHERE id = ?", Boolean.class, rootId));
    }

    private String exAdminState(UUID companyUserId) {
        return jdbcTemplate.queryForObject(
                "SELECT cu.status || ' / ' || u.status FROM company_user cu "
                        + "JOIN app_user u ON u.id = cu.user_id WHERE cu.id = ?",
                String.class, companyUserId);
    }

    private List<String> roleCodesOf(UUID companyUserId) {
        return jdbcTemplate.queryForList(
                "SELECT r.code FROM company_user_role cur JOIN role r ON r.id = cur.role_id "
                        + "WHERE cur.company_user_id = ?",
                String.class, companyUserId);
    }

    private int membershipCount(UUID companyId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE company_id = ?", Integer.class, companyId);
        return count == null ? 0 : count;
    }

    /**
     * O único artefato do convite é o SHA-256 do token. Não há coluna, tabela ou endpoint que
     * devolva o token bruto — é por isso que a recuperação por convite não é executável por um
     * operador sozinho.
     */
    private boolean rawInviteTokenExistsAnywhere() {
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM company_user WHERE invite_token_hash IS NOT NULL "
                        + "AND invite_token_hash !~ '^[a-f0-9]{64}$'",
                Integer.class);
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns "
                        + "WHERE table_name = 'company_user' AND column_name LIKE '%token%'",
                String.class);
        assertThat(columns).containsExactly("invite_token_hash");
        return rows != null && rows > 0;
    }

    // ═════════════════════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═════════════════════════════════════════════════════════════════════════════════════

    /** Login real: o token é emitido por {@code AuthServiceImpl} e validado pelo filtro real. */
    private String login(UUID userId, String rawPassword, UUID companyId) throws Exception {
        String body = companyId == null
                ? "{\"email\":\"" + emailOf(userId) + "\",\"password\":\"" + rawPassword + "\"}"
                : "{\"email\":\"" + emailOf(userId) + "\",\"password\":\"" + rawPassword
                        + "\",\"companyId\":\"" + companyId + "\"}";
        MvcResult result = mockMvc.perform(post("/internal/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return "Bearer " + readJson(result).get("accessToken").asText();
    }

    private String emailOf(UUID userId) {
        return jdbcTemplate.queryForObject("SELECT email FROM app_user WHERE id = ?",
                String.class, userId);
    }

    private JsonNode readJson(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String inviteBody(UUID companyId, String email) {
        return inviteBodyWithRoles(companyId, email, "\"COMPANY_ADMIN\"");
    }

    private String inviteBodyWithRoles(UUID companyId, String email, String rawRoleIds) {
        return "{\"companyId\":\"" + companyId + "\",\"email\":\"" + email + "\","
                + "\"name\":\"Admin Convidado\",\"roleIds\":[" + rawRoleIds + "]}";
    }

    private static String sha256Hex(String raw) throws Exception {
        return sha256HexStatic(raw);
    }

    private static String sha256HexStatic(String raw) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void seedRoles() {
        jdbcTemplate.update("INSERT INTO role (code, type, description) VALUES "
                + "('PLATFORM_ADMIN', 'PLATFORM', 'Platform administrator'), "
                + "('PLATFORM_SUPPORT', 'PLATFORM', 'Platform support'), "
                + "('COMPANY_ADMIN', 'COMPANY', 'Company administrator'), "
                + "('COMPANY_MEMBER', 'COMPANY', 'Company member') ON CONFLICT (code) DO NOTHING");
    }

    /**
     * O mesmo par do seed {@code V20260906001}: superusuário de plataforma ancorado numa
     * empresa interna. É o ator {@code PLATFORM_ADMIN} real, com senha conhecida.
     */
    private void seedPlatformCompanyWithRealAdmin() {
        insertCompany(PLATFORM_COMPANY, "Atlas Platform Gate", "atlas-platform-gate", "11144477735");
        insertUser(PLATFORM_ADMIN_USER, "admin@atlas.local", "Administrador da Plataforma",
                ATLAS_PASSWORD_HASH, "ACTIVE");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                        + "VALUES (?, ?, ?, 'ACTIVE')",
                PLATFORM_ADMIN_MEMBERSHIP, PLATFORM_COMPANY, PLATFORM_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                        + "SELECT ?, id FROM role WHERE code IN ('PLATFORM_ADMIN', 'COMPANY_ADMIN') "
                        + "ON CONFLICT DO NOTHING",
                PLATFORM_ADMIN_MEMBERSHIP);
    }

    /**
     * O tenant em estado quebrado real: raiz fechada, ex-admin bloqueado globalmente com
     * membership SUSPENDED e grant dormente na raiz (preservado, mas inválido), nenhum
     * {@code EVERYONE}.
     */
    private void seedBrokenTenant(UUID companyId, UUID rootId, UUID exAdminUserId,
                                  UUID exAdminMembershipId, String tag, String slug, String document) {
        insertCompany(companyId, "Tenant Quebrado Gate " + tag, slug, document);
        jdbcTemplate.update("INSERT INTO folders (id, company_id, parent_id, code, name, path, depth, "
                        + "inherit_permissions) VALUES (?, ?, NULL, 'ROOT', 'Raiz', ?, 0, FALSE)",
                rootId, companyId, "/" + rootId + "/");
        insertUser(exAdminUserId, "ex.admin@" + tag + ".local", "Ex Admin Bloqueado",
                null, "BLOCKED_GLOBAL");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status, suspension_source) "
                + "VALUES (?, ?, ?, 'SUSPENDED', 'GLOBAL_BLOCK')", exAdminMembershipId, companyId, exAdminUserId);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = 'COMPANY_ADMIN' ON CONFLICT DO NOTHING",
                exAdminMembershipId);
        jdbcTemplate.update("INSERT INTO node_grant (company_id, resource_type, resource_id, "
                + "subject_user_id, subject_everyone, level, granted_by, grant_origin) "
                + "VALUES (?, 'FOLDER', ?, ?, FALSE, 4, ?, 'ROOT_SEEDER')",
                companyId, rootId, exAdminMembershipId, exAdminUserId);
    }

    /** Membro ACTIVE não-admin: dá um token com {@code company_id} do tenant para observar o 503. */
    private void seedActiveProbeMember(UUID companyId, UUID userId, UUID membershipId,
                                      String tag, String roleCode) {
        insertUser(userId, "probe@" + tag + ".local", "Membro Ativo",
                ATLAS_PASSWORD_HASH, "ACTIVE");
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, userId);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code = ? ON CONFLICT DO NOTHING",
                membershipId, roleCode);
    }

    /** O {@code PLATFORM_ADMIN} como membro ACTIVE (não-admin) do tenant quebrado. */
    private void seedActivePlatformMemberInside(UUID companyId, UUID membershipId) {
        jdbcTemplate.update("INSERT INTO company_user (id, company_id, user_id, status) "
                + "VALUES (?, ?, ?, 'ACTIVE')", membershipId, companyId, PLATFORM_ADMIN_USER);
        jdbcTemplate.update("INSERT INTO company_user_role (company_user_id, role_id) "
                + "SELECT ?, id FROM role WHERE code IN ('PLATFORM_ADMIN', 'COMPANY_MEMBER') "
                + "ON CONFLICT DO NOTHING", membershipId);
    }

    private void insertCompany(UUID id, String legalName, String slug, String document) {
        jdbcTemplate.update("INSERT INTO company (id, legal_name, trade_name, document, slug, status, type, "
                        + "main_email, address_json, timezone, locale, settings) "
                        + "VALUES (?, ?, ?, ?, ?, 'ACTIVE', 'LEGAL_ENTITY', ?, '{}'::jsonb, "
                        + "'America/Sao_Paulo', 'pt_BR', '{}'::jsonb)",
                id, legalName, legalName, document, slug, slug + "@atlas.local");
    }

    private void insertUser(UUID id, String email, String name, String passwordHash, String status) {
        jdbcTemplate.update("INSERT INTO app_user (id, email, name, password_hash, status) "
                + "VALUES (?, ?, ?, ?, ?)", id, email, name, passwordHash, status);
    }
}
