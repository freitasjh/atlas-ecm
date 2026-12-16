# Security Standard — Atlas ECM

**FONTE DA VERDADE** de segurança do Atlas ECM (web, API e — como alvo futuro — mobile).
Todo endpoint, DTO, query, arquivo, segredo e decisão de autenticação deste repositório é julgado
por este arquivo. Ele é a **régua**, nunca o atestado: onde o código ainda não atende, o desvio está
listado em §5 com `arquivo:linha` e o débito correspondente.

Nível de conformidade alvo: **ASVS 4.x Nível 2 (web/API)** e **MASVS 2.x L2 (mobile, alvo)**.
Base de referência adicional: OWASP Top 10 (2021), OWASP API Security Top 10 (2023), WSTG/MASTG,
NIST SP 800-63B, CWE Top 25 (2024).

> **Regra de níveis de garantia.** Cada regra deste arquivo é ancorada em **padrão externo verificável**
> (marcado `[externo]`, com URL em §6) ou em **regra explícita do projeto** (marcado `[projeto]`, com
> caminho). Regra sem uma das duas ancoragens não entra aqui.

---

## 1. Princípios aplicáveis

### 1.1 Princípios

1. **Deny-by-default.** Ausência de permissão é negação. Nenhum endpoint responde em nome de um
   principal não autenticado sem estar explicitamente declarado como público (§3.1.2). Ausência de
   contexto de tenant é recusa, não bypass.
   `[projeto: backend/security/impl/.../config/SecurityConfig.java:49 — anyRequest().authenticated()]`
2. **Fail-safe defaults.** Configuração ausente, inválida ou ilegível degrada para *recusar*, nunca
   para *liberar*. Enforçamento de ACL incompleto derruba a readiness em vez de permitir.
   `[projeto: backend/bootstrap/src/main/resources/application.properties:26-27 — atlas.acl.enforcement.enabled
   fail-closed]`
3. **Menor privilégio.** Papel não recebe código de permissão por conveniência. A matriz
   papel→código é hardcoded e auditável, não configurável em runtime.
   `[projeto: backend/security/impl/.../permission/PermissionCatalog.java:88-135]`
4. **Defesa em profundidade.** Autorização em **duas camadas que não se substituem** (§3.1.3), mais
   guarda de tenant, mais validação de tipo de arquivo, mais sanitização de resposta.
5. **Auditoria.** Ação de segurança relevante (mudança de ACL, autenticação, negação) é registrada
   com correlação suficiente para investigação, sem segredo no log.
   `[externo: OWASP Logging Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html]`
6. **Alvo ≠ estado atual.** Este documento declara as duas coisas separadamente e nunca apresenta
   uma como a outra.

### 1.2 Vocabulário de garantia (obrigatório em relatório de segurança)

| Nível | Significado |
|---|---|
| 🟢 **runtime** | existe mecanismo executável que nega / bloqueia (gate, interceptor, `deny`); verificável por IT |
| 🟠 **parcial** | mecanismo existe mas é evadível, in-memory, ou sem cobertura de teste que o prove |
| 🟡 **processo** | depende de disciplina humana; nenhum mecanismo nega |
| 🔴 **aberto** | declarado como não atendido hoje (§5) |

### 1.3 Exceções

Nenhuma decisão de segurança pode divergir deste arquivo sem **registro de exceção**: quem decidiu,
qual item do checklist é afetado, motivo, mitigação compensatória e data de revisão. Exceção não
apaga o desvio; ela o move para §5 com nota de aceite. Aplicar exceção a um item do checklist de §4
exige o mesmo registro e **não** converte o item em verde: o checklist passa a `partial` com o item
nomeado.

---

## 2. Mapeamento a padrões externos

### 2.1 O que é alvo, o que é referência e o que NÃO é

| Padrão | Estatuto neste projeto | Observação de aderência |
|---|---|---|
| **OWASP Top 10 (2021)** | **alvo** — as 10 categorias são revisadas em toda fase (checklist A01–A10 em §2.3) | aplicável integralmente ao backend/servlet |
| **OWASP API Security Top 10 (2023)** | **alvo** — API1 (BOLA) e API5 (BFLA) são os riscos estruturais deste produto (ACL de nó, dois planos de autorização) | aplicável; referência principal de modelagem de risco |
| **OWASP ASVS 4.x — alvo Nível 2** | **alvo** | L2 = "aplicações que tratam dados sensíveis"; é o nível que o processo invoca. ASVS **4.0.3** é a versão fixada pelo processo |
| **OWASP ASVS 5.0.0** | **referência de leitura** — é a versão estável vigente publicada; migrar para ela é decisão de arquitetura (ADR) e ainda **não** ocorreu | não citar ASVS 5 como se o projeto já verificasse contra ele |
| **OWASP MASVS 2.x + MASTG** | **alvo FUTURO** — não há cliente mobile neste repositório (ver §3.5) | nenhuma conformidade MASVS é atestada hoje |
| **OWASP WSTG** | **referência de método** para o passo manual de verificação | usado nos itens que exigem prova além do IT |
| **NIST SP 800-63B** | **referência** para política de senha e ciclo de vida de autenticador | apenas as seções de senha/autenticador são usadas |
| **CWE Top 25 (2024)** | **referência** de classificação em relatório de achado | não é gate |
| **OWASP ASVS L3 / MATURITY L3, MASVS-R (resiliência), FAPI, PCI-DSS, SOC 2, ISO 27001** | **NÃO são alvo** | declará-los como atendidos seria atestado falso |

### 2.2 Autoridade de conformidade

- O **único** veredito de segurança aceito é produzido pela skill `.agents/skills/security-review/SKILL.md`,
  que executa §4 deste arquivo.
- Auditoria profunda (STRIDE, taint tracking, CVE reachability) é do subagente `security-engineer`.
- Um veredito sem os 14 itens de §4 contados individualmente é inválido.

### 2.3 Checklist OWASP Top 10 (2021) — A01 a A10

Cada linha nomeia a **regra do projeto** que endereça a categoria e onde ela é verificada.

| # | Categoria | Regra do projeto que endereça | Verificado em |
|---|---|---|---|
| A01 | Broken Access Control | §3.1.3 (duas camadas), §3.2 (tenant + anti-oracle) | itens 1 e 2 de §4 |
| A02 | Cryptographic Failures | §3.1.4 (BCrypt/Argon2id), §3.1.5 (RS256 + `iss`/`aud`/`exp`), §3.1.7 (TLS) | itens 5, 6 e 7 |
| A03 | Injection | §3.1.6 (query parametrizada, proibido concatenar) | itens 3 e 4 |
| A04 | Insecure Design | §3.1.8 (rate limit + quota), §3.3 (upload), §3.1.9 (tamanho de payload) | itens 11 e 3 |
| A05 | Security Misconfiguration | §3.1.10 (headers), §3.1.11 (stacktrace), §3.1.12 (actuator/swagger) | itens 8 e 13 |
| A06 | Vulnerable and Outdated Components | §3.1.13 (auditoria de dependências) | item 12 |
| A07 | Identification and Authentication Failures | §3.1.4, §3.1.5, §3.1.14 (lockout, revogação, rotação, MFA) | itens 5 e 6 |
| A08 | Software and Data Integrity Failures | §3.1.15 (dependência pinada por lockfile; verificação de integridade de conteúdo por hash) | itens 12 e 4 |
| A09 | Security Logging and Monitoring Failures | §3.1.16 (evento de segurança + anti-log-injection) | item 11 |
| A10 | Server-Side Request Forgery (SSRF) | §3.1.17 (fetch server-side só por allowlist) | item 8 |

---

## 3. Regras do projeto, por superfície

### 3.1 Web / API

#### 3.1.1 Plano de gestão × plano de tenant

Rotas de gestão (`/internal/registrations`, `/internal/auth/login`, `/internal/company-users/accept`,
`/actuator/health`) **não** carregam `@TenantScoped`. Toda rota de recurso corporativo carrega.
`[projeto: backend/commons/api/.../tenant/TenantScoped.java:8-20]`

#### 3.1.2 Endpoints públicos — lista fechada

A lista de rotas públicas é **fechada** e vive em um único ponto. Adicionar rota pública é mudança
de superfície de ataque e exige exceção registrada (§1.3).
`[projeto: SecurityConfig.java:44-49]`

Estado atual da lista (confirmado): `POST /internal/registrations(/**)`, `POST /internal/auth/login`,
`POST /internal/company-users/accept`, `GET /actuator/health(/**)`.
`[projeto: backend/security/impl/.../config/SecurityConfig.java:44-47]`

#### 3.1.3 Autorização em DUAS camadas — não se substituem

| Camada | O que decide | Onde vive |
|---|---|---|
| **L1 — papel → código** | quais **códigos de permissão** o papel possui (27 códigos, matriz hardcoded) | `backend/security/impl` · `PermissionCatalog` |
| **L2 — ACL de nó** | qual **privilégio efetivo** o sujeito tem sobre aquele nó (maior privilégio, herança, *allow-only*) | `backend/access-control` |

- `@HasPermission("<CODIGO>")` é **obrigatório** em todo handler de `/internal/**` de recurso, e o
  código **DEVE** existir no catálogo. Código desconhecido é negação, não liberação.
  `[projeto: backend/security/impl/.../interceptor/PermissionInterceptor.java:54-60]`
- L1 sozinho não decide acesso a recurso: L2 é obrigatório no caminho de leitura/escrita de nó.
- Nenhuma das duas substitui a outra; um endpoint que só tem L1 sobre recurso com ACL é um defeito.
  `[externo: OWASP Authorization Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html]`

#### 3.1.4 Senhas

- Armazenamento **DEVE** ser BCrypt (custo mínimo 10) ou Argon2id. Texto puro, hash fraco
  (MD5/SHA-1/SHA-256 sem sal) e criptografia reversível são **falha bloqueante**.
  `[projeto: backend/identity/impl/.../auth/LocalAuthenticationProvider.java:21,29]`
- Política de senha **DEVE** ser validada server-side e espelhada no cliente apenas como UX.
  `[projeto: backend/identity/impl/.../service/PasswordPolicy.java]`
- `[externo: NIST SP 800-63B §5.1.1 — https://pages.nist.gov/800-63-3/sp800-63b.html]`
- MFA: **alvo** para perfis privilegiados (`PLATFORM_ADMIN`, `COMPANY_ADMIN`); hoje **não existe**
  (§5 D-05).
  `[externo: OWASP MFA Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Multifactor_Authentication_Cheat_Sheet.html]`

#### 3.1.5 Token e sessão

- Algoritmo **RS256** (ou ES256). `none` e HS\* com segredo compartilhado são proibidos.
- A validação **DEVE** cobrir assinatura, `alg` do header, `iss`, `aud` e `exp`.
  `[projeto: backend/identity/impl/.../infra/jwt/JwtProvider.java:60-63,116-119]`
- Chave privada **DEVE** vir de configuração (§3.4). Gerar par efêmero silenciosamente em runtime é
  degradação não declarada (§5 D-07).
- Expiração curta (≤15 min). `[projeto: JwtProvider.java:40]`
- **Revogação**: logout e troca de senha **DEVEM** invalidar o token emitido. Hoje só a troca de senha
  revoga (§5 D-03).
- **Rotação de refresh**: alvo obrigatório para sessão longa. Hoje **não existe** refresh (§5 D-04).
- Estado é stateless (`SessionCreationPolicy.STATELESS`); CSRF está desabilitado e essa é uma
  **decisão aceita enquanto** o token não for transportado em cookie. Se o transporte migrar para
  cookie, proteção CSRF passa a ser obrigatória (gatilho de reavaliação).
  `[projeto: SecurityConfig.java:40-41]`
  `[externo: OWASP CSRF Prevention Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html]`
  `[externo: Spring Security CSRF — https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html]`
- Token **não** pode aparecer em URL, query string, log ou mensagem de erro.
  `[externo: OWASP JWT Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/JSON_Web_Token_Cheat_Sheet.html]`

#### 3.1.6 Consultas

- JPQL e SQL **DEVEM** ser parametrizados (`setParameter` / bind). **PROIBIDO** concatenar valor de
  entrada em query.
- Ordenação vinda do cliente **DEVE** passar por allowlist de propriedades antes de entrar na query.
  `[projeto: backend/identity/impl/.../repository/CompanyUserRepository.java:247-251]`
- `ORDER BY`/coluna/`LIKE` construídos a partir de entrada sem allowlist é **falha bloqueante**.
  `[externo: OWASP SQL Injection Prevention Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html]`
  `[externo: CWE-89 / CWE-943 no CWE Top 25 2024 — https://cwe.mitre.org/top25/archive/2024/2024_cwe_top25.html]`

#### 3.1.7 Transporte

- Produção **DEVE** servir apenas HTTPS com TLS 1.2+ (alvo: TLS 1.3) e HSTS.
- O componente que **termina** TLS (proxy reverso / balanceador / ingress) é quem emite o HSTS; se a
  aplicação não termina TLS, ela **não** é a fonte da asserção — e declarar o item como verificado a
  partir do `application.properties` é atestado falso.
- O perfil de produção **não existe** neste repositório hoje; portanto o item 7 de §4 está
  **verificável apenas por configuração de implantação** (ver §4 item 7).

#### 3.1.8 Controle de volume

- Rate limiting é **obrigatório** em: login, troca de senha, auto-cadastro de empresa, registro
  público, upload/criação de documento e criação de pasta de primeiro nível na raiz.
  `[projeto: backend/identity/impl/.../service/AuthServiceImpl.java:91-94,147-150;
  backend/registration/impl/.../RegistrationRateLimiter.java;
  backend/company/impl/.../ratelimit/CompanyCreateRateLimiter.java;
  backend/document/impl/.../infra/ratelimit/DocumentUploadRateLimiter.java]`
- Resposta de rate limit é `429` com `Retry-After`; lockout de conta é `423`.
  `[projeto: backend/security/impl/.../web/advice/GlobalExceptionHandler.java:62-70,140-143]`
- **Quota**: toda métrica de consumo declarada em contrato (`storage_quota_bytes`, contagem de pastas
  na raiz) **DEVE** ter enforcement no caminho de escrita. Métrica sem enforcement é campo decorativo
  (§5 D-02).
- Paginação **DEVE** ter teto server-side (nunca `size` livre do cliente).
  `[projeto: backend/document/web/internal/.../DocumentControllerV1.java:290-293]`
  `[externo: OWASP ASVS 4.x V13 (API) — https://github.com/OWASP/ASVS/tree/v4.0.3]`

#### 3.1.9 Validação de entrada

- Todo DTO de entrada **DEVE** ter `@Valid` e constraints de Bean Validation; violação responde `406`
  com lista de campos (nunca eco do payload).
  `[projeto: .agents/rules/backend-coding-standards.md — @Valid em DTO de entrada]`
- Validação **server-side é a única** que conta; validação só no cliente é ausência de validação.
- Projeção de saída **DEVE** usar DTO explícito — serializar entidade é proibido (vazamento de campo).
  `[projeto: .agents/rules/backend-coding-standards.md — DTOs Input/Response separados]`
- Corpo de requisição tem limite de tamanho declarado.
  `[projeto: application.properties:19-20 — multipart 25MB/26MB, 413]`

#### 3.1.10 Headers de segurança

- Headers exigidos na resposta de API: `X-Content-Type-Options: nosniff`, `X-Frame-Options` (ou CSP
  `frame-ancestors`), `Cache-Control` para conteúdo privado, `Content-Security-Policy` na resposta que
  entrega a SPA, `Strict-Transport-Security` sob HTTPS.
- `Content-Security-Policy` **não** vem habilitado por padrão no Spring Security: exige configuração
  explícita. Ausência de CSP é desvio declarado (§5 D-09).
  `[externo: OWASP HTTP Headers Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/HTTP_Headers_Cheat_Sheet.html]`
  `[externo: OWASP CSP Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Content_Security_Policy_Cheat_Sheet.html]`
  `[externo: Spring Security — https://docs.spring.io/spring-security/reference/servlet/exploits/headers.html]`
- **CORS**: quando qualquer origem distinta consumir a API, a allowlist **DEVE** ser exata (origem
  explícita, nunca `*` com credencial, nunca reflexo do header `Origin`). Hoje **não há** configuração
  CORS no backend; o dev usa proxy do Vite (§5 D-10).

#### 3.1.11 Erros

- `server.error.include-stacktrace=never` em produção. `[projeto: application.properties:6]`
- Exceção não mapeada responde `500` genérico, sem classe, sem framework, sem SQL, sem nome de tabela.
  `[projeto: GlobalExceptionHandler.java:312-316]`
- Rota inexistente responde `404` com o **mesmo** literal anti-oracle das demais ausências (§3.2), e o
  log da rota é saneado e truncado (sem `CR`/`LF`, sem query string).
  `[projeto: GlobalExceptionHandler.java:281-310]`

#### 3.1.12 Superfície operacional

- `actuator`: expor apenas `health`; nenhum endpoint de leitura de configuração, beans, env ou heap.
  `[projeto: application.properties:28-31]`
- Documentação de API (`/v3/api-docs/**`, `/swagger-ui/**`) **DEVE** estar desligada ou restrita em
  produção. Ela **não** pode ser pública; hoje é acessível a **qualquer principal autenticado**, sem
  chave de desligamento por perfil (§5 D-08).
  `[projeto: SecurityConfig.java:48]`

#### 3.1.13 Dependências

- Toda dependência de produção **DEVE** estar no lockfile versionado (`package-lock.json` no
  frontend; versões gerenciadas pelo BOM em `backend/dependencies/pom.xml`).
- CVE **alta/crítica** sem mitigação justificada é **falha bloqueante**.
- Auditoria rodada por comando reproduzível, com relatório anexado. Hoje o repositório **não tem**
  tooling de auditoria (§5 D-15).
  `[externo: OWASP Dependency-Check — https://owasp.org/www-project-dependency-check/]`
  `[externo: npm audit — https://docs.npmjs.com/cli/v10/commands/npm-audit]`
  `[externo: OWASP A06:2021 — https://owasp.org/Top10/A06_2021-Vulnerable_and_Outdated_Components/]`

#### 3.1.14 Autenticação — fluxos de risco

- **Lockout** por tentativas de senha, independente de rate limit por IP.
  `[projeto: AuthServiceImpl.java:95-97,99-111]`
- **Logout** revoga o token no servidor (§3.1.5). Cliente limpar o token **não** é revogação.
- **Primeiro acesso**: `must_change_password` é restrição efetiva no token (`mcp`), e o caminho que a
  satisfaz é a troca de senha.
  `[projeto: JwtProvider.java:97-98; backend/security/impl/.../interceptor/MustChangePasswordInterceptor.java]`
- Enumeração de usuário é **falha bloqueante**: "e-mail inexistente" e "senha incorreta" **DEVEM**
  produzir a mesma resposta.
  `[projeto: AuthServiceImpl.java:99-111 — as duas falhas lançam InvalidCredentialsException]`

#### 3.1.15 Integridade

- Conteúdo endereçado por hash (`content_hash`) e dedup por `(company_id, content_hash)` — versão é
  identificada pelo hash, não pelo nome do arquivo.
  `[projeto: backend/document/impl/.../entity/ContentEntity.java:24;
  backend/document/impl/.../repository/ContentRepository.java:46-48]`
- Evento de domínio publicado **após** a transação de escrita; consumer de fila futuro **DEVE** ser
  idempotente.
  `[externo: OWASP A08:2021 — https://owasp.org/Top10/A08_2021-Software_and_Data_Integrity_Failures/]`

#### 3.1.16 Auditoria e log

- Eventos de segurança **DEVEM** ser registrados: login com sucesso, login com falha, lockout, rate
  limit atingido, negação de autorização, mudança de ACL, exclusão de dado.
- Log **NUNCA** contém: senha, token, hash de senha, corpo de requisição com dado pessoal, valor de
  segredo. Log **NUNCA** é montado com valor controlado pelo atacante sem saneamento (anti log
  injection): remover caracteres de controle, descartar query string, truncar com marcador explícito.
  `[projeto: GlobalExceptionHandler.java:288-310]`
  `[externo: OWASP Logging Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html]`
  `[externo: OWASP A09:2021 — https://owasp.org/Top10/A09_2021-Security_Logging_and_Monitoring_Failures/]`

#### 3.1.17 SSRF

- Nenhum fetch server-side para URL fornecida pelo cliente. Se um recurso futuro exigir, aplicar
  allowlist de host **e** bloqueio de faixas de IP privadas/loopback/metadata.
- Hoje o projeto **não** possui fetch server-side dirigido por cliente (não alegar conformidade
  A10 por ausência: é ausência de superfície, não controle implementado).
  `[externo: OWASP SSRF Prevention Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html]`

### 3.2 Multi-tenancy (crítico)

1. **Toda** tabela corporativa carrega `company_id UUID NOT NULL` com FK e índice; toda query que
   projeta ou escreve recurso corporativo filtra por `company_id`.
   `[projeto: .agents/rules/db-migration-flyway.md — tabela corporativa com tenant_id]`
2. O tenant corrente vem do **claim do token** (`company_id`), nunca de header, query param ou corpo
   controlado pelo cliente.
   `[projeto: backend/commons/impl/.../filter/CompanyContextFilter.java:52-71]`
3. Rota `@TenantScoped` sem contexto resolvido responde **404 uniforme antes do handler**, para
   qualquer papel. `[projeto: TenantContextInterceptor.java:47-56]`
4. **404 anti-oracle é a regra de resposta para ausência de escopo.** Recurso de outro tenant, recurso
   inexistente e recurso sem READ **DEVEM** produzir corpos **byte-idênticos**. `403` fica reservado à
   negação de permissão dentro do escopo já resolvido. Responder `403` para "não é seu" é **falha
   bloqueante**.
   `[projeto: GlobalExceptionHandler.java:46-53,146-150]`
   `[externo: OWASP API Security 2023 API1 BOLA — https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/]`
5. Consulta de sujeito com escopo **DEVE** usar lookup `id AND company_id` e devolver vazio, não
   exceção — e **não** materializar PII só para responder "existe?".
   `[projeto: .agents/rules/backend-coding-standards.md — leitura de sujeito com escopo (anti-oracle)]`
6. Dado derivado por tenant (raiz física, ACL padrão, área pessoal) **DEVE** ser semeado no caminho de
   criação em runtime **e** ter migração de convergência idempotente.
   `[projeto: AGENTS.md — provimento da raiz por TenantRootProvisioner + convergência]`
7. A raiz do tenant tem baseline `ROOT_BASELINE` **node-local**: nunca propaga por herança. Cliente
   tentando escrever `EVERYONE` na raiz é recusado (`422`); remover o baseline é `409`.
   `[projeto: backend/access-control/impl/.../resolver/NodePermissionResolver.java:86-104;
   backend/access-control/impl/.../service/RootWriteGuard.java:198-220]`
8. Área pessoal ("Meus Documentos") é owner-only e **não-compartilhável**: o veto é server-side e
   cobre usuário, grupo e `EVERYONE`; não-dono recebe **404** (não `403`).
   `[projeto: .agents/rules/backend-coding-standards.md — veto server-side (dono-only)]`

### 3.3 Arquivos e conteúdo

1. **Tipo**: allowlist de extensão **e** verificação de magic bytes. Confiar no `Content-Type` do
   cliente ou na extensão isolada é **falha bloqueante**.
   `[projeto: backend/document/impl/.../infra/validation/MagicBytesValidator.java:18-32;
   backend/document/impl/.../service/DocumentServiceImpl.java:172-173]`
2. **Tamanho**: limite declarado e resposta `413` machine-coded.
   `[projeto: application.properties:19-20; DocumentControllerV1.java:242-249]`
3. **Malware**: todo conteúdo enviado **DEVE** passar por scanner antes de ser servido. Um bean de
   scanner que não varre é pior que ausência de scanner, porque cria confiança falsa (§5 D-01).
   `[projeto: backend/document/api/.../port/MalwareScanner.java;
   backend/document/impl/.../infra/scan/NoOpMalwareScanner.java:16-18]`
   `[externo: OWASP File Upload Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html]`
4. **Download**: nome de arquivo saneado (sem caminho, sem `"`/`;`, ASCII seguro) e
   `Content-Disposition: attachment`; bytes servidos como `application/octet-stream` com
   `X-Content-Type-Options: nosniff`; `Cache-Control: private, no-store`.
   `[projeto: DocumentControllerV1.java:219-227,262-274]`
5. **Rendition / preview / thumbnail**: quando existirem, **DEVEM** passar pelo mesmo gate de
   autorização do conteúdo original (L2 no nó) e pela mesma sanitização de nome. Hoje **não existe**
   nenhum endpoint de rendition/preview — não alegar controle implementado.
6. **Armazenamento**: caminho derivado de chave controlada pelo servidor; resolução **DEVE** ficar
   confinada à raiz do tenant (bloqueio de path traversal).
   `[projeto: backend/document/impl/.../infra/storage/LocalFileSystemContentStorage.java:104-109]`
7. **Quota**: ver §3.1.8.

### 3.4 Segredos

1. **PROIBIDO** segredo em código versionado, default de `application.properties`, teste, fixture,
   mensagem de log, corpo de resposta, URL ou query string.
   `[externo: OWASP Secrets Management Cheat Sheet — https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html]`
2. Segredo **DEVE** entrar por configuração/ambiente com placeholder explícito.
   `[projeto: application.properties:9-17,22 — placeholders do tipo VAR:default]`
3. **PROIBIDO** default permissivo para segredo de produção. Chave JWT ausente em produção é **parada
   de implantação**, não geração silenciosa (§5 D-07).
4. Configuração sensível (string de conexão, chave, token de terceiro) **não** é logada, nem em
   `DEBUG`; log de configuração é proibido.
5. `.env`, keystores, `*.pem`, `*.jks` **não** entram no versionamento.

### 3.5 Mobile (MASVS 2.x) — alvo futuro, sem atestado

Não existe cliente mobile neste repositório. Nada de MASVS é verificado hoje. Quando houver:

| Área | Regra obrigatória (alvo) | Controle MASVS 2.x |
|---|---|---|
| Armazenamento de token | Keychain (iOS) / Keystore (Android); nunca `SharedPreferences`/`NSUserDefaults` em claro | `MASVS-STORAGE` |
| Transporte | TLS obrigatório, sem cleartext, sem `trust-all`, sem pin desabilitado | `MASVS-NETWORK` |
| Autenticação | biometria como fator local; sessão revogável server-side | `MASVS-AUTH` |
| Criptografia | primitivas da plataforma; sem chave hardcoded no binário | `MASVS-CRYPTO` |
| Código | sem segredo embutido, sem `debuggable` em release, R8/ProGuard ativo | `MASVS-CODE` |

Referências: `https://mas.owasp.org/MASVS/` · `https://mas.owasp.org/MASVS/05-MASVS-STORAGE/` ·
`https://mas.owasp.org/MASVS/06-MASVS-CRYPTO/` · `https://mas.owasp.org/MASVS/07-MASVS-AUTH/` ·
`https://mas.owasp.org/MASVS/08-MASVS-NETWORK/` · `https://mas.owasp.org/MASVS/10-MASVS-CODE/` ·
`https://mas.owasp.org/MASTG/` (release MASVS v2.1.0: `https://github.com/OWASP/masvs/releases/tag/v2.1.0`).

Enquanto o item 14 de §4 for `N/A`, o veredito de segurança **não** pode declarar cobertura mobile.

---

## 4. Checklist zero-tolerance — 14 itens

Executado pela skill `security-review` (Fase 4 / Fase 4.5) e pelo subagente `security-engineer`.
Para cada item: **o que é verificado** · **como se verifica** · **o que conta como falha bloqueante**
· **evidência que o revisor anexa**. Um item sem forma de verificação não existe neste checklist.

| # | Item | Cobertura do checklist da skill `security-review` |
|---|---|---|
| 1 | Autorização server-side por endpoint | item "Controle de acesso server-side … `@HasPermission`" |
| 2 | Isolamento multi-tenant + 404 anti-oracle | *(adição do projeto — risco estrutural)* |
| 3 | Validação de entrada server-side | item "Input validation server-side … `@Valid`" |
| 4 | Consultas parametrizadas | item "SQL/JPQL parametrizado" |
| 5 | Hash de senha forte + política | item "Senhas com Argon2id/bcrypt" |
| 6 | Ciclo de vida do token (RS256, `iss`/`aud`/`exp`, revogação, rotação) | item "JWT RS256/ES256 …" + A07 (logout/refresh) |
| 7 | Transporte TLS 1.2+ e HSTS | item "HTTPS/TLS 1.2+ em produção" |
| 8 | Headers de segurança (CSP, nosniff, X-Frame-Options) | item "Security headers configurados" |
| 9 | Frontend sem HTML não sanitizado | item "Zero `v-html`…" |
| 10 | Segredos fora de código, log, URL e resposta | item "Sem segredos em código versionado…" |
| 11 | Controle de volume: rate limiting e quota | item "Rate limiting em autenticação…" |
| 12 | Dependências auditadas (zero CVE alta sem mitigação) | item "Dependências auditadas…" |
| 13 | Actuator/Swagger restritos em produção | item "Actuator/Swagger protegidos em produção" |
| 14 | Mobile MASVS 2.x (alvo futuro) | item "Mobile (se aplicável)…" |

### Item 1 — Autorização server-side por endpoint

- **Verifica**: todo handler de recurso responde apenas com permissão L1 válida; a lista de endpoints
  públicos é a fechada de §3.1.2 e nenhuma rota nova entrou nela sem exceção.
- **Como**: (a) para cada controller em `backend/*/web/**`, contar `@HasPermission` × anotações de
  mapeamento e justificar cada diferença; (b) `./mvnw verify -Dit.test=L1EnforcementIT -Pintegration`
  e `./mvnw verify -Dit.test=AclSecuritySweepIT,AclDefaultDenyIT -Pintegration`;
  (c) ler `SecurityConfig.java:44-49` e casar com a lista justificada.
  Contagem atual (confirmada em 2026-10-16): 15 classes varridas em `backend/*/web/**` (uma é classe
  de suporte, sem endpoint), **73 anotações de mapeamento** e **68 `@HasPermission`** — ou seja **5
  rotas sem anotação**, todas justificadas: `RegistrationController` (1, `permitAll`),
  `AuthController` (3 — login público, logout e troca de senha self-service com identidade do token)
  e `CompanyUserController#accept` (1, `permitAll`). Todo código de permissão usado em produção existe
  nos 27 do catálogo; o único código fora do catálogo (`SOME_UNKNOWN_CODE`) aparece apenas em
  `PermissionInterceptorTest.java:47`, como prova de negação fail-closed.
- **Falha bloqueante**: rota de recurso sem `@HasPermission`; rota sem `@TenantScoped` que manipula
  recurso corporativo; código de permissão inexistente no catálogo; diferença não justificada na
  contagem.
- **Evidência**: saída da contagem (comando + resultado) **e** nome do IT + resultado verde.

### Item 2 — Isolamento multi-tenant + 404 anti-oracle

- **Verifica**: nenhuma leitura/escrita cruza `company_id`; ausência de escopo é indistinguível de
  inexistência; raiz e área pessoal respeitam §3.2.
- **Como**: `./mvnw verify -Dit.test=GlobalRowScopeIT,AntiOracleResponseIT,DeniedResponseProjectionIT,InternalRouteNotFoundIT,GlobalBlockTenantBoundaryIT -Pintegration`;
  comparação literal do corpo `404` entre "outro tenant" e "não existe"; revisão de query nova para
  presença de `company_id`; para mudança em raiz/pessoal, `RootSystemBaselineIT`,
  `AclMemberRootPersonalSecMatrixIT`, `PersonalFolderVetoIT`, `RootOnboardingIT`.
- **Falha bloqueante**: `403` onde §3.2 exige `404`; corpo de `404` divergente entre os dois casos;
  query de recurso corporativo sem filtro de tenant; grant de cliente do tipo `EVERYONE` aceito na
  raiz; partição não-dono da área pessoal aceita.
- **Evidência**: diff literal dos dois corpos `404` + nome dos ITs verdes.

### Item 3 — Validação de entrada server-side

- **Verifica**: todo DTO de entrada tem `@Valid` + constraints; violação responde `406` com campos;
  nenhuma entidade é serializada na resposta.
- **Como**: `./mvnw verify -Dit.test=DocumentControllerIT,CompanyUserControllerIT,RegistrationControllerIT -Pintegration`
  (casos `400`/`406`); busca por handler `@RequestBody`/`@RequestParam` sem `@Valid`; busca por
  retorno de tipo `*Entity` em controller.
- **Falha bloqueante**: endpoint sem validação de entrada; resposta com entidade/`Entity`; eco do
  payload recebido no corpo de erro.
- **Evidência**: lista de handlers com `@Valid` conferida + ITs de validação verdes.

### Item 4 — Consultas parametrizadas

- **Verifica**: zero concatenação de valor em JPQL/SQL; ordenação por allowlist; paginação com teto.
- **Como**: varredura por padrão de interpolação
  (`grep -rnE 'createQuery\(.*\+ [a-z]|createNativeQuery\(.*\+ [a-z]' backend --include='*.java'`)
  e leitura de cada ocorrência; confirmar `setParameter` em toda query com valor variável; confirmar
  allowlist de `Sort` (`CompanyUserRepository.buildOrderBy`).
- **Falha bloqueante**: qualquer query montada com valor de entrada; `ORDER BY`/`LIKE`/nome de
  coluna vindo de entrada sem allowlist; `size` de página sem teto.
- **Evidência**: comando grep + saída (vazia ou com a justificativa de cada ocorrência) + paths lidos.

### Item 5 — Hash de senha forte + política

- **Verifica**: armazenamento BCrypt (≥10) ou Argon2id; política de senha aplicada no servidor;
  mensagem de credencial inválida não diferencia usuário inexistente de senha errada.
- **Como**: leitura de `LocalAuthenticationProvider.java:21,29`; `./mvnw test -pl identity/impl -Dtest=PasswordPolicyTest`;
  `./mvnw verify -Dit.test=ChangePasswordControllerIT,AuthControllerIT -Pintegration` (senha fraca,
  confirmação divergente, senha igual à atual, credencial inválida).
- **Falha bloqueante**: hash fraco/reversível; política só no cliente; resposta distinguindo usuário
  inexistente de senha incorreta (enumeração).
- **Evidência**: linha do encoder + saída dos testes verdes.

### Item 6 — Ciclo de vida do token

- **Verifica**: RS256; validação de assinatura, `alg`, `iss`, `aud`, `exp`; expiração ≤15 min;
  revogação efetiva no logout; rotação de refresh quando existir sessão longa; chave de configuração.
- **Como**: leitura de `JwtProvider.java:38-63,77-125,140-157`; `./mvnw test -pl identity/impl -Dtest=JwtProviderTest,JwtProviderMcpTest`;
  `./mvnw verify -Dit.test=AuthControllerIT,ChangePasswordControllerIT -Pintegration`; prova por
  requisição com token revogado (`401`).
- **Falha bloqueante**: algoritmo simétrico/`none`; `iss`/`aud`/`exp` não validados; expiração longa
  sem rotação; logout que não invalida token no servidor; par de chaves efêmero em produção.
- **Evidência**: trecho do verifier + resultado do teste de token revogado. **Hoje: `partial`** por
  §5 D-03, D-04 e D-06 — declarar o item nomeando o débito.

### Item 7 — Transporte TLS 1.2+ e HSTS

- **Verifica**: produção serve apenas HTTPS, TLS ≥1.2, HSTS presente, redirecionamento de `http`.
- **Como**: não é verificável pelo `application.properties` (a aplicação não termina TLS). Verificar
  na configuração de implantação (proxy/ingress/balanceador) e por requisição real:
  `curl -sSI https://<host>/actuator/health` e `openssl s_client -connect <host>:443 -tls1_2`.
- **Falha bloqueante**: HTTP servindo API em produção; TLS <1.2 aceito; ausência de HSTS em host
  HTTPS; `http` redirecionando para `https` sem HSTS em produção.
- **Evidência**: saída dos dois comandos + caminho do arquivo de configuração do terminador.
  **Hoje: `not verifiable`** — não existe perfil/ambiente de produção neste repositório (declarar o
  item como não verificável é a resposta correta; assumir verde é atestado falso).

### Item 8 — Headers de segurança

- **Verifica**: presença e valor dos headers de §3.1.10 na resposta de API e na resposta da SPA.
- **Como**: requisição autenticada e captura de headers (`curl -sSD - -o /dev/null -H 'Authorization: Bearer <t>' <url>`);
  IT dedicado que asserta headers (não existe hoje — criar no primeiro ciclo que tocar
  `SecurityConfig`); leitura de `SecurityConfig.java:38-51` para saber o que é default e o que é
  omitido.
- **Falha bloqueante**: ausência de `nosniff` em resposta que serve bytes; ausência de
  `X-Frame-Options`/`frame-ancestors`; ausência de CSP na resposta da SPA; `Access-Control-Allow-Origin: *`
  com credencial; CORS refletindo `Origin`.
- **Evidência**: dump literal dos headers + commit do IT de asserção. **Hoje: `partial`** — ver
  §5 D-09 e D-10.

### Item 9 — Frontend sem HTML não sanitizado

- **Verifica**: zero `v-html`, `innerHTML`, `outerHTML`, `insertAdjacentHTML` com dado de origem
  servidor fora de teste; nenhum `eval`/`new Function` com dado.
- **Como**: `grep -rn "v-html\|innerHTML\|outerHTML\|insertAdjacentHTML\|new Function(" frontend/src`
  e classificar cada ocorrência (teste × produção). Hoje as ocorrências são apenas em `*.spec.ts`.
- **Falha bloqueante**: `v-html` recebendo dado de API; `innerHTML` em componente de produção;
  renderização de HTML de terceiro sem sanitizador.
- **Evidência**: comando + saída + classificação por arquivo.

### Item 10 — Segredos fora de código, log, URL e resposta

- **Verifica**: nenhum segredo literal no repositório; segredo por configuração; nada sensível em log,
  URL ou corpo de resposta.
- **Como**: varredura por material de chave e credencial
  (`grep -rnE 'BEGIN (RSA )?PRIVATE KEY|password\s*=\s*"[^$]|secret\s*=\s*"[^$]|api[_-]?key\s*=\s*"' backend frontend --include='*.java' --include='*.properties' --include='*.ts' --include='*.vue'`);
  revisão de placeholders em `application.properties`; busca por `log.*(password|token|secret)`;
  busca por token em query string.
- **Falha bloqueante**: segredo versionado (mesmo "de teste"); default de produção apontando para
  credencial real; token em URL; senha/token/hash em log.
- **Evidência**: comando + saída + lista de placeholders conferidos.

### Item 11 — Controle de volume: rate limiting e quota

- **Verifica**: rate limit ativo nos fluxos de §3.1.8; `429`/`423` com `Retry-After`; toda quota
  declarada em contrato tem enforcement no caminho de escrita; evento de segurança logado em falha de
  login e em negação.
- **Como**: `./mvnw verify -Dit.test=AuthControllerIT,RegistrationControllerIT,CompanyControllerIT,DocumentControllerIT -Pintegration`
  (casos `429`/`423`); leitura dos rate limiters; busca por uso de `storageQuotaBytes`/
  `maxStorageBytes` **no caminho de escrita** (hoje: nenhum — §5 D-02); busca por log de falha de
  login (hoje: ausente — §5 D-13).
- **Falha bloqueante**: fluxo de autenticação sem rate limit; quota declarada sem enforcement;
  limiter sem resultado de teste; ausência de log para falha de autenticação.
  (Rate limiter in-memory é `🟠 parcial`, não falha bloqueante por si — ver §5 D-12.)
- **Evidência**: ITs verdes + resultado da busca pelo enforcement de quota + linhas de log citadas.

### Item 12 — Dependências auditadas

- **Verifica**: zero CVE crítica/alta sem mitigação registrada; lockfiles presentes; comando de
  auditoria executado no ciclo.
- **Como**: `cd backend && ./mvnw org.owasp:dependency-check-maven:check` (plugin **ainda não**
  configurado — §5 D-15) e `cd frontend && npm audit --production`; conferir presença de
  `frontend/package-lock.json` e das versões geridas por `backend/dependencies/pom.xml`.
- **Falha bloqueante**: CVE crítica/alta alcançável sem mitigação; dependência sem lockfile/versão
  pinada; auditoria não executada (ausência de execução **não** é item verde).
- **Evidência**: relatório (`dependency-check-report.html`/saída do `npm audit`) anexado + lista de
  CVE com veredito de alcançabilidade. **Hoje: `not verifiable`** até o tooling existir.

### Item 13 — Actuator/Swagger restritos em produção

- **Verifica**: `actuator` expõe apenas `health`; docs de API não públicas e desligadas ou restritas
  em produção; nenhuma rota de leitura de configuração/ambiente.
- **Como**: requisições de verificação (`curl -sS -o /dev/null -w '%{http_code}' <host>/actuator/env`,
  `<host>/actuator/beans`, `<host>/v3/api-docs`, `<host>/swagger-ui/index.html`) e leitura de
  `application.properties:28-31` + `SecurityConfig.java:44-49`.
- **Falha bloqueante**: `actuator/env`, `/beans`, `/heapdump`, `/threaddump` ou `/configprops` expostos;
  `/v3/api-docs/**` ou `/swagger-ui/**` acessível sem autenticação; documentos de API habilitados em
  produção sem restrição.
- **Evidência**: códigos HTTP dos quatro endpoints + linhas de configuração.
  **Hoje: `partial`** — actuator restrito ✅, docs alcançável por qualquer principal autenticado e sem
  chave de desligamento (§5 D-08).

### Item 14 — Mobile MASVS 2.x (alvo futuro)

- **Verifica**: existência de cliente mobile. **Não existindo, o item é `N/A` e o veredito de
  segurança declarará cobertura mobile ausente** — nunca "atendido".
- **Como**: confirmar ausência de projeto mobile no repositório; quando existir, aplicar §3.5 com
  MASTG e anexar os testes correspondentes.
- **Falha bloqueante**: existir cliente mobile sem §3.5 aplicada; declarar MASVS atendido sem
  verificação; segredo/cleartext/*trust-all* no app.
- **Evidência**: declaração explícita `N/A — sem cliente mobile neste repositório` (estado atual),
  ou relatório MASTG quando existir.

### Fecho do checklist

O veredito é `pass` somente com **14/14** contados; qualquer item `partial`, `not verifiable` ou
`N/A sem cliente mobile` rebaixa o veredito para `partial` e **nomeia o motivo**. Bloquear archive é
obrigatório quando qualquer item for falha bloqueante por §4.

---

## 5. Desvios conhecidos (régua × estado atual)

Confirmados por leitura de código em 2026-10-16. Todos são **estado atual**, não alvo. Nenhum foi
corrigido por este documento.

| ID | Alvo (§) | Estado atual | `arquivo:linha` | Garantia | Débito |
|---|---|---|---|---|---|
| **D-01** | todo conteúdo escaneado (§3.3.3) | varrer é no-op; o único bean loga e retorna | `backend/document/impl/src/main/java/br/com/fusionlf/ecm/document/impl/infra/scan/NoOpMalwareScanner.java:16-18` (chamado em `.../service/DocumentServiceImpl.java:174`) | 🔴 aberto | implementar scanner real ou quarentena; hoje grave como confiança falsa |
| **D-02** | quota com enforcement (§3.1.8) | `storage_quota_bytes` é coluna/DTO de `company` sem nenhuma leitura no caminho de escrita de documento | `backend/company/dbupdate/.../company/V20260903001__create_company.sql:23`; `backend/company/impl/.../entity/CompanyEntity.java:80-81`; ausência em `DocumentServiceImpl.java:155-211` | 🔴 aberto | recusar upload que exceda a quota **antes** de gravar |
| **D-03** | logout revoga (§3.1.5) | `logout` responde `204` sem revogar; `revoke` só é chamado na troca de senha | `backend/identity/web/internal/.../controller/AuthController.java:54-61`; `AuthServiceImpl.java:184` | 🟠 parcial | chamar `jwtProvider.revoke` no logout |
| **D-04** | rotação de refresh (§3.1.5) | não existe endpoint de refresh; expiração fixa de 15 min e re-login | `backend/identity/impl/.../infra/jwt/JwtProvider.java:40`; nenhum endpoint de refresh no `identity/web` | 🟠 parcial | refresh rotativo com detecção de reuso |
| **D-05** | MFA para perfil privilegiado (§3.1.4) | nenhum TOTP/WebAuthn no repositório | ausência global em `backend/**` (busca por `totp`/`mfa` retorna só teste de claim `mcp`) | 🔴 aberto | MFA para `PLATFORM_ADMIN`/`COMPANY_ADMIN` |
| **D-06** | revogação compartilhada (§3.1.5) | deny-list de `jti` em `ConcurrentHashMap` de instância única; sem Redis/persistência | `backend/identity/impl/.../infra/jwt/JwtProvider.java:49,140-157` | 🟠 parcial | revogação compartilhada (Redis/tabela) — hoje restart e multi-instância perdem a revogação |
| **D-07** | chave por configuração, fail-closed (§3.1.5, §3.4.3) | sem `JWT_PRIVATE_KEY` gera par RSA efêmero com `warn` e sobe | `JwtProvider.java:176-193`; `application.properties:14-17` | 🟠 parcial | falhar o boot em produção quando a chave não vier do ambiente |
| **D-08** | docs restritas/desligadas em produção (§3.1.12) | `/v3/api-docs/**` e `/swagger-ui/**` exigem apenas **qualquer** autenticação; sem chave de desligamento por perfil | `SecurityConfig.java:48` | 🟠 parcial | flag por perfil (off em prod) |
| **D-09** | CSP + headers assertados (§3.1.10) | sem configuração de `headers()`; `nosniff`/`X-Frame-Options` vêm dos defaults do Spring Security, sem nenhum teste que os asserte; CSP ausente na SPA | `SecurityConfig.java:38-51`; `frontend/index.html` (sem meta CSP) | 🟠 parcial | CSP + IT de asserção de headers |
| **D-10** | CORS com allowlist exata (§3.1.10) | nenhuma configuração CORS no backend; dev resolve por proxy do Vite | ausência em `backend/**/*.java`; `frontend/vite.config.ts:16-18` | 🟠 parcial | allowlist explícita quando houver origem distinta |
| **D-11** | token não exfiltrável por XSS (§3.1.5) | token em `localStorage`, sem CSP que reduza execução | `frontend/src/modules/auth/store/useAuthStore.ts:26,50-51,127,139` | 🟠 parcial | risco residual: XSS ⇒ roubo de token. Mitigar com CSP (D-09) ou transporte alternativo |
| **D-12** | rate limit distribuído (§3.1.8) | limiters em `ConcurrentHashMap` por instância | `backend/registration/impl/.../RegistrationRateLimiter.java:25`; `backend/company/impl/.../ratelimit/CompanyCreateRateLimiter.java:17-18`; `backend/document/impl/.../infra/ratelimit/DocumentUploadRateLimiter.java:17` | 🟠 parcial | back-end compartilhado quando houver mais de uma instância |
| **D-13** | evento de segurança em falha (§3.1.16) | as **6 rejeições de login** de `AuthServiceImpl.authenticate` (`:93,97,103,109,114,122` — rate limit, lockout, credencial inválida nos dois ramos, bloqueio global e membership inativa) emitem **1 linha `WARN`** com motivo enumerado e sem e-mail/senha/hash/token; o sucesso (`:136`) segue logado — corrigido **na origem** pelo ciclo `security-login-hardening` (`.spec/bugs/security-login-hardening/`, limite `L-5`) | `AuthServiceImpl.java:93,97,103,109,114,122` (rejeições) × `:136` (sucesso); helper `:145-154` | 🟢 fechado na origem **apenas para as 6 rejeições acima** (a `D-13` anterior também exigia "negação", que **não** foi entregue) | remanescentes declarados no ciclo, **não** entregues nesta rodada: (a) **negação de autorização sem evento** — ausência de membership com `companyId` (`AuthServiceImpl.java:252`) e ausência de membership ativa no login global (`:306`) não emitem nada, embora o `§3.1.16` exija evento para "negação de autorização"; (b) os `400` de entrada em branco (`:85`, `:88`) e a causa do catch-all (`:141`) também não emitem evento (`L-4` — causa preservada e descartada) |
| **D-14** | erro genérico (§3.1.11) | as duas mensagens internas da cadeia de login foram removidas **na origem**; o **remanescente** é o handler devolvendo `ex.getMessage()` a qualquer `BaseException` | `GlobalExceptionHandler.java:205` (remanescente); corrigidos em `AuthServiceImpl.java:123` e `:141` | 🟠 parcial | allowlist/censura no `handleBase` — decisão ratificada: **opção (b)**, handler intocado (D-14 parcial) |
| **D-15** | auditoria de dependências rodada (§3.1.13) | sem plugin OWASP Dependency-Check em nenhum `pom.xml`; sem script `audit` no frontend | ausência em `backend/**/pom.xml`; `frontend/package.json` (scripts: `dev`,`build`,`preview`,`test:run`,`lint`) | 🔴 aberto | wiring do tooling + relatório anexado por ciclo |
| **D-16** | auditoria de operacao de documento (§3.1.16) | RESOLVIDO (C-10): trilha `audit_event` (ADR-001) + recorder nos servicos de escrita e download 200 auditado (ADR-002); login/negacoes seguem no C-20 (D-13). EXCECAO NOMEADA (C-11/ADR-001): `audit_event` mutavel so via janela auditada — funcoes guardadas `SECURITY DEFINER` (dono DBA, predicado no banco) + DISABLE/ENABLE TRIGGER por lote com run commitado antes; fora da janela, trigger+REVOKE intactos. Excecao C-11 (ADR-002): `client_ip` zeravel so pela segunda funcao guardada dentro da janela auditada do purge (predicado duplo por titular); trilha intacta no restante (pseudonimos orfaos); operacao de erasure auditada na linha do run (`retention_purge_run`), sem `audit_event` (run global sem companyId) | `V20261217001` (audit); `V20261218001`/`V20261218002`; `LgpdErasureIT` | resolvido | — |

### 5.1 Candidatos investigados e **NÃO** confirmados — não repetir como desvio

Registrado para impedir que a régua seja citada com fato falso:

| Alegação | Verificação | Conclusão |
|---|---|---|
| "Swagger/OpenAPI **público** no `SecurityConfig`" | `SecurityConfig.java:48` usa `.authenticated()`, não `permitAll` | **não é público.** O desvio real é D-08 (alcançável por qualquer autenticado, sem chave de desligamento) |
| "`Content-Disposition` não sanitizado" | `DocumentControllerV1.java:219-227` + `sanitizeFilename` `:262-274`; IT asserta presença (`DocumentControllerIT.java:253`) | **está sanitizado** (nome reduzido, sem caminho, `"`/`;` removidos, `attachment` + `octet-stream`). É força, não desvio |
| "`@HasPermission` ausente em endpoints" | contagem 2026-10-16: 15 classes varridas, 73 mapeamentos, 68 `@HasPermission` — 5 rotas sem anotação, todas públicas/self-service justificadas | **não confirmado** como defeito; item 1 é verificação contínua, não débito aberto |
| "Concatenção de entrada em query" | varredura por interpolação: 0 ocorrências; a única concatenação é fragmento literal + `ORDER BY` com allowlist | **não confirmado**; item 4 é verificação contínua |
| "`v-html` no frontend" | `grep` em `frontend/src`: ocorrências apenas em `*.spec.ts` | **não confirmado**; item 9 é verificação contínua |

### 5.2 Exceções registradas (§1.3)

Cada exceção nomeia **quem decidiu**, **item afetado**, **motivo**, **mitigação compensatória** e
**data de revisão**. Exceção não apaga o desvio — ela o move para cá com nota de aceite, e o item
do checklist passa a `partial`, nunca `pass`.

#### EX-01 — `metadata_definition` sem `company_id` (aceita em 2026-10-27)

| Campo | Conteúdo |
|---|---|
| **Item afetado** | §3.2.1 — "toda tabela corporativa carrega `company_id UUID NOT NULL` com FK e índice" |
| **Estado do código** | `metadata_definition` (`backend/metadata/dbupdate/.../V20260910002__create_metadata.sql:28-39`) tem `document_type_id` + FK `ON DELETE CASCADE`, **sem** `company_id`. O isolamento de tenant é **derivado**: `metadata_definition → document_type.company_id` |
| **Quem decidiu** | owner do produto, em 2026-10-27, ao ratificar a recomendação **A5** do RESEARCH de `prd-metadados-ricos` (`.spec/prd/prd-metadados-ricos/RESEARCH.md`), no portão de abertura do ADR (a) |
| **Motivo** | é tabela **filha** de `document_type`, cuja linha já carrega o tenant; duplicar `company_id` cria uma segunda fonte de verdade para o mesmo fato e uma obrigação de mantê-la consistente em toda escrita (risco de divergência silenciosa entre o pai e o filho) |
| **Mitigação compensatória** | (1) **proibido** consultar `metadata_definition` sem join por `document_type_id` que carregue `company_id`; (2) IT de isolamento dedicado — **criado** em `backend/bootstrap/src/test/java/br/com/fusionlf/ecm/bootstrap/it/metadata/MetadataDefinitionTenantIT.java` (5 testes, 2 tenants, 4 verbos cruzados com `404` byte-idêntico + leitura escopada); gatilho de revisão da EX-01 (onda 7, até 2027-06-17) **intacto**; a garantia permanece 🟠 — o IT não muda o nível da exceção
| **Garantia declarada** | 🟠 **parcial** — a garantia é de **processo + teste**, não estrutural. Não há `NOT NULL company_id` no banco impedindo escrita cross-tenant por bug de aplicação |
| **Condição de revisão** | **obrigatória** na onda 7 (`prd-schema-per-tenant`, C-21): com schema por tenant, a pergunta "esta tabela precisa de `company_id`?" muda de resposta, e esta exceção **não** se estende automaticamente ao novo regime. Revisar antes do primeiro ADR daquela onda — **até 2027-06-17** |
| **Onde nasceu** | `.spec/prd/prd-metadados-ricos/RESEARCH.md` A5 (alternativas e trade-off); decisão registrada em `workflow-state.json` → `excecoes_seguranca` |

> Se a onda 7 não chegar até a data de revisão, a exceção **revisa mesmo sem a onda**: ausência de
> revisão na data converte a aceitação em desvio aberto (`D-nn`) e o item correspondente do §4 volta
> a ser `partial` com o motivo nomeado.

---

## 6. Fontes

Todas verificadas em **2026-10-16** por requisição HTTP com `curl -sS -o /dev/null -w "%{http_code}" -L`
(retorno `200`), a partir desta máquina.

### 6.1 Padrões

| Fonte | URL |
|---|---|
| OWASP Top 10 (2021) | https://owasp.org/Top10/ |
| OWASP Top 10 A01 Broken Access Control | https://owasp.org/Top10/A01_2021-Broken_Access_Control/ |
| OWASP Top 10 A02 Cryptographic Failures | https://owasp.org/Top10/A02_2021-Cryptographic_Failures/ |
| OWASP Top 10 A03 Injection | https://owasp.org/Top10/A03_2021-Injection/ |
| OWASP Top 10 A04 Insecure Design | https://owasp.org/Top10/A04_2021-Insecure_Design/ |
| OWASP Top 10 A05 Security Misconfiguration | https://owasp.org/Top10/A05_2021-Security_Misconfiguration/ |
| OWASP Top 10 A06 Vulnerable and Outdated Components | https://owasp.org/Top10/A06_2021-Vulnerable_and_Outdated_Components/ |
| OWASP Top 10 A07 Identification and Authentication Failures | https://owasp.org/Top10/A07_2021-Identification_and_Authentication_Failures/ |
| OWASP Top 10 A08 Software and Data Integrity Failures | https://owasp.org/Top10/A08_2021-Software_and_Data_Integrity_Failures/ |
| OWASP Top 10 A09 Security Logging and Monitoring Failures | https://owasp.org/Top10/A09_2021-Security_Logging_and_Monitoring_Failures/ |
| OWASP Top 10 A10 Server-Side Request Forgery | https://owasp.org/Top10/A10_2021-Server-Side_Request_Forgery_%28SSRF%29/ |
| OWASP API Security Top 10 (2023) | https://owasp.org/API-Security/editions/2023/en/0x11-t10/ |
| OWASP API1:2023 Broken Object Level Authorization | https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/ |
| OWASP API5:2023 Broken Function Level Authorization | https://owasp.org/API-Security/editions/2023/en/0xa5-broken-function-level-authorization/ |
| OWASP ASVS (projeto) | https://owasp.org/www-project-application-security-verification-standard/ |
| OWASP ASVS 4.0.3 (árvore) | https://github.com/OWASP/ASVS/tree/v4.0.3 |
| ASVS 4.0.3 — níveis L1/L2/L3 | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x03-Using-ASVS.md |
| ASVS 4.0.3 — V2 Authentication | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x11-V2-Authentication.md |
| ASVS 4.0.3 — V3 Session Management | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x12-V3-Session-management.md |
| ASVS 4.0.3 — V4 Access Control | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x12-V4-Access-Control.md |
| ASVS 4.0.3 — V5 Validation/Sanitization/Encoding | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x13-V5-Validation-Sanitization-Encoding.md |
| ASVS 4.0.3 — V7 Error Logging | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x15-V7-Error-Logging.md |
| ASVS 4.0.3 — V8 Data Protection | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x16-V8-Data-Protection.md |
| ASVS 4.0.3 — V12 Files and Resources | https://github.com/OWASP/ASVS/blob/v4.0.3/4.0/en/0x20-V12-Files-Resources.md |
| ASVS 5.0.0 (estável vigente — referência de leitura, não é o alvo fixado) | https://github.com/OWASP/ASVS/releases/tag/v5.0.0_release |
| OWASP MASVS 2.x | https://mas.owasp.org/MASVS/ |
| MASVS v2.1.0 (release) | https://github.com/OWASP/masvs/releases/tag/v2.1.0 |
| MASVS-STORAGE | https://mas.owasp.org/MASVS/05-MASVS-STORAGE/ |
| MASVS-CRYPTO | https://mas.owasp.org/MASVS/06-MASVS-CRYPTO/ |
| MASVS-AUTH | https://mas.owasp.org/MASVS/07-MASVS-AUTH/ |
| MASVS-NETWORK | https://mas.owasp.org/MASVS/08-MASVS-NETWORK/ |
| MASVS-PLATFORM | https://mas.owasp.org/MASVS/09-MASVS-PLATFORM/ |
| MASVS-CODE | https://mas.owasp.org/MASVS/10-MASVS-CODE/ |
| OWASP MASTG | https://mas.owasp.org/MASTG/ |
| OWASP WSTG | https://owasp.org/www-project-web-security-testing-guide/ |
| NIST SP 800-63B (Digital Identity Guidelines — Authentication) | https://pages.nist.gov/800-63-3/sp800-63b.html |
| CWE Top 25 (2024) | https://cwe.mitre.org/top25/archive/2024/2024_cwe_top25.html |

### 6.2 Cheat Sheets e documentação de plataforma

| Fonte | URL |
|---|---|
| OWASP Authorization Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html |
| OWASP SQL Injection Prevention Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html |
| OWASP File Upload Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/File_Upload_Cheat_Sheet.html |
| OWASP JWT Cheat Sheet (`JSON_Web_Token_Cheat_Sheet`) | https://cheatsheetseries.owasp.org/cheatsheets/JSON_Web_Token_Cheat_Sheet.html |
| OWASP Secrets Management Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Secrets_Management_Cheat_Sheet.html |
| OWASP Logging Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Logging_Cheat_Sheet.html |
| OWASP HTTP Headers Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/HTTP_Headers_Cheat_Sheet.html |
| OWASP CSP Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Content_Security_Policy_Cheat_Sheet.html |
| OWASP CSRF Prevention Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html |
| OWASP MFA Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Multifactor_Authentication_Cheat_Sheet.html |
| OWASP Session Management Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html |
| OWASP SSRF Prevention Cheat Sheet | https://cheatsheetseries.owasp.org/cheatsheets/Server_Side_Request_Forgery_Prevention_Cheat_Sheet.html |
| Spring Security — Security Headers | https://docs.spring.io/spring-security/reference/servlet/exploits/headers.html |
| Spring Security — CSRF | https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html |
| OWASP Dependency-Check | https://owasp.org/www-project-dependency-check/ |
| npm audit | https://docs.npmjs.com/cli/v10/commands/npm-audit |

### 6.3 Fontes internas (regra explícita do projeto)

| Fonte | Caminho |
|---|---|
| Padrões de codificação backend | `.agents/rules/backend-coding-standards.md` |
| Padrões de codificação frontend | `.agents/rules/frontend-coding-standards.md` |
| Migrações Flyway (tenant_id obrigatório) | `.agents/rules/db-migration-flyway.md` |
| Testes de integração (401/403, isolamento, IDOR) | `.agents/rules/backend-integration-tests.md` |
| Testes unitários | `.agents/rules/backend-unit-tests.md` |
| Harness (H1–H7: suite, E2E, evidência) | `.agents/rules/workflow-rules.md` §5 |
| Skill que executa §4 | `.agents/skills/security-review/SKILL.md` |
| Auditoria profunda | `.agents/agents/security-engineer/AGENT.md` |
| Comandos canônicos da suite | `harness.config.json` (`commands.suiteFull`) |

> Histórico: `harness.config.json` já declarou `riskPaths`/`escalateOnRisk` como mecanismo de escalada E2E; as chaves eram inertes e foram removidas em 2026-11-28. Hoje a exigência de evidência para `**/security/**` e `**/auth/**` vem de `gates.evidence=enforce` e do bloqueio H3 em `e2e.steps`, não de chaves mortas.
