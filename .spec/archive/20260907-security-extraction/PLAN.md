# PLAN — Extração BC `security` (fase 2, refactor sem comportamento)

> Move puro bootstrap → security. Zero mudança de comportamento, zero mudança de contrato HTTP.
> Fase 1 (registration) concluída, review zero 🔴/🟡. Pré-requisito: Verify/Archive fase 1 ou execução em sequência sem sobreposição de arquivos (conjuntos disjuntos — sem conflito).

## 1. system_overview

`backend/bootstrap/src/main` ainda abriga 2 arquivos vivos fora do papel de bootstrap (agregar + `AtlasEcmApplication` + `application.properties`):
- `bootstrap/config/JwtPrincipal.java` — **órfão comprovado**: zero imports em `main` fora do próprio arquivo (grep `JwtPrincipal` só acerta teste `commons` com `StubJwtPrincipal` próprio + ITs que citam `GlobalExceptionHandler` local). Sucessor funcional já existe: `AuthenticatedPrincipal` em security-api (usado por `JwtAuthenticationFilter`).
- `bootstrap/web/advice/GlobalExceptionHandler.java` (+ `GlobalExceptionHandlerTest.java`) — advice real aplicado no Boot; pertence ao runtime de segurança/web, não ao bootstrap.

`backend/security/` já contém: `api/{auth/AuthenticatedPrincipal, permission/HasPermission, service/ (vazio)}` e `impl/{config/SecurityConfig, config/WebMvcConfig, filter/JwtAuthenticationFilter, interceptor/PermissionInterceptor}`. Falta só o advice + teste do interceptor (hoje órfão em `bootstrap/src/test/.../config/HasPermissionInterceptorTest.java` — testa `PermissionInterceptor` do security-impl mas mora no bootstrap e não roda no módulo dono).

Solução: mover advice + 2 testes para `security-impl`, **deletar** `JwtPrincipal` (morto), limpar diretórios vazios (`web/controller|dto|mapper`, `seed`). `SecurityConfig` (permit rules) **não se move** — já está no lugar certo, byte-identical.

## 2. component_diagram

```mermaid
flowchart TB
  subgraph BOOT["bootstrap (thin — alvo)"]
    APP["AtlasEcmApplication<br/>(scan: fusionlf.ecm + fusionlf.atlas.ecm)"]
    PROPS["application.properties"]
  end
  subgraph SEC_API["security/api (contratos, zero deps)"]
    HP["@HasPermission"]
    AP["AuthenticatedPrincipal"]
  end
  subgraph SEC_IMPL["security/impl (runtime)"]
    SEC["SecurityConfig<br/>(permit rules)"]
    JWT["JwtAuthenticationFilter<br/>(porta TokenIssuer → identity-api)"]
    PI["PermissionInterceptor"]
    GEH["GlobalExceptionHandler<br/>(← move, novo)"]
  end
  subgraph WEBS["company/identity/registration-web"]
    CTL["controllers (importam só security-api)"]
  end
  WEBS -->|compile: security-api| SEC_API
  SEC_IMPL -->|compile: security-api, identity-api| SEC_API
  BOOT -->|agrega tudo| SEC_IMPL
  BOOT -->|agrega| WEBS
  JWT -.->|TokenIssuer.validate| ID["identity-api"]
```

Dependências acíclicas preservadas: nenhum `web → security-impl`; webs consomem só `security-api` (anotação). `security-impl → identity-api` (porta `TokenIssuer`/`TokenClaims`) já existe.

## 3. api_contracts (inalterados — gate de regressão)

| Endpoint / caso | Esperado (antes = depois) |
|---|---|
| `POST /internal/registrations` válido | `201` + `Location` + JWT RS256 |
| conflito doc | `409` |
| rate excedido (6ª req / 5-min/IP, reuso mesmo doc conta) | `429` + header `Retry-After: 60` + `retryAfterSeconds` no body |
| conta travada | `423` + `Retry-After` |
| `GET /protected-resource` anônimo | `403` body genérico `Forbidden: authentication required` (sem vazar nome da permissão) |
| `POST /internal/auth/login` | `permitAll` (regra SecurityConfig intacta) |
| `/actuator/health`, `/v3/api-docs/**`, `/swagger-ui/**` | `permitAll` intactos |

## 4. data_model

N/A — security não tem persistência (sem entidades, sem Flyway). Gate entidade×migration não se aplica.

## 5. trade_offs (decisões)

| # | Decisão | Alternativa rejeitada | Porquê |
|---|---|---|---|
| D1 | Advice vai para `security-impl` (`impl/web/advice/`), não `commons` | `commons/impl` como advice global | Advice importa `identity.api.exception.*`; commons não pode depender de identity (quebraria aciclicidade; commons é shared kernel). Security-impl já depende de identity-api. |
| D2 | `JwtPrincipal` **deletado**, não migrado | Migrar para security-api como contrato | Zero usos em `main` (grep); `AuthenticatedPrincipal` cobre o caso com getters tipados e é o tipo efetivamente posto no `SecurityContext` pelo filtro. Migrar morto = carregar dívida. |
| D3 | Sem módulo `security-web` novo | `security/{api,impl,web}` simétrico | Só 1 classe web (advice, `@RestControllerAdvice` sem controller/dto). KISS: `impl/web/advice` sinaliza runtime web dentro do impl. |
| D4 | Renomear teste → `PermissionInterceptorTest` no move | Manter nome `HasPermissionInterceptorTest` | Nome antigo descreve a anotação; a unidade sob teste é `PermissionInterceptor`. Rename-with-move trivial, alinha convenção `*Test` ↔ classe. |
| D5 | Pacote security-api divergente mantido (`...atlas.ecm.security.api.*`) | Renomear para `...ecm.security.api.*` | `AtlasEcmApplication.scanBasePackages` cobre ambos os roots; renomear pacote público = churn em 3+ webs sem benefício. |
| D6 | `service/` vazio em security-api: sem ação | Criar portas novas | `TokenIssuer`/`TokenClaims` já vivem em identity-api (dono correto do domínio token). |

## 6. Estrutura alvo

```
backend/security/impl/src/main/java/br/com/fusionlf/ecm/security/impl/
├── config/SecurityConfig.java        (intacto)
├── config/WebMvcConfig.java          (intacto)
├── filter/JwtAuthenticationFilter.java (intacto)
├── interceptor/PermissionInterceptor.java (intacto)
└── web/advice/GlobalExceptionHandler.java  (NOVO — move, só troca package)
backend/security/impl/src/test/java/br/com/fusionlf/ecm/security/impl/
├── web/advice/GlobalExceptionHandlerTest.java   (NOVO — move, só troca package)
└── interceptor/PermissionInterceptorTest.java   (NOVO — move + rename D4)
backend/bootstrap/src/main/java/br/com/fusionlf/ecm/
├── AtlasEcmApplication.java          (intacto)
└── bootstrap/                        (REMOVER: config/JwtPrincipal.java,
                                       web/advice/GlobalExceptionHandler.java,
                                       dirs vazios web/controller|dto|mapper, seed/)
backend/bootstrap/src/test/.../bootstrap/
├── config/HasPermissionInterceptorTest.java (REMOVER — migrado)
├── web/advice/GlobalExceptionHandlerTest.java (REMOVER — migrado)
├── schema/SchemaAlignmentTest.java   (intacto)
└── web/{controller,mapper}/          (vazios — verificar, remover se vazios)
```

Maven: `security-impl/pom.xml` **adiciona** `spring-boot-starter-validation` (compile — handler importa `jakarta.validation.*`) + `starter-test`, `webmvc-test`, `security-test` (test). Ordem do reactor inalterada (security antes de registration/bootstrap já vale no root pom).

## 7. Riscos e mitigação

| Risco | Severidade | Mitigação / gate |
|---|---|---|
| Troca de pacote do advice deixa controllers sem advice | Alta | `@RestControllerAdvice` sem `basePackages` + scan cobre `br.com.fusionlf.ecm.**` → destino `...security.impl.web.advice` continua detectado. Gate: smoke Boot 201/409/429/401/403 reais (T4.2). |
| `JwtPrincipal` usado por código não grepado (reflexão, XML) | Baixa | Grep em `*.java` + `*.properties/*.xml/*.yml` antes de deletar (T3.2); `mvn clean install` full como rede. |
| Teste migrado não roda no módulo novo (falta dep teste) | Média | T2.1 adiciona deps teste antes do move; gate `mvn test -pl security/impl` verde. |
| ITs com stub local (`CompanyControllerIT`, `UserControllerIT`, `AuthControllerIT`, `RegistrationControllerTestAdvice`) divergem do advice real | Baixa | Stubs locais não importam bootstrap — move não os quebra. Divergência real×stub é débito P3 futuro (registrar, não bloquear). |
| `service/` vazio confunde | Baixa | Sem ação (D6); documentado aqui. |

## 8. Fora de escopo (não fazer)

- Renomear pacote security-api (D5); criar `security-web`; mover `SecurityConfig` (já está certo); unificar stubs locais dos ITs; mexer em permit rules; qualquer mudança de comportamento.
