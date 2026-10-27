# Backend Coding Standards

Padrões de codificação para o backend Atlas ECM (Java 21 + Spring Boot 4.1.1 + PostgreSQL LTS + Flyway + Quartz + Redis + Solr + RabbitMQ).

## Proibido

- **Lombok**: NUNCA usar. Getters, setters, construtores escritos manualmente.
- `@Autowired` em campo: usar injeção por construtor (Spring recomenda).
- **Undertow**: NÃO usar. Projeto usa Tomcat (Servlet 6.1 compat).
- Acoplar domínio a infra: nunca importar `Quartz`, `Redis (Lettuce/Jedis)`, `SolrJ`, `amqp-client/RabbitMQ`, `S3/MinIO` ou `JPA/EntityManager` dentro de `api/` modules.

## Stack & Infra Boundaries

| Infra | Onde vive | Abstração no domínio |
|-------|-----------|----------------------|
| **PostgreSQL + Flyway** | `commons/impl` + `bootstrap` (datasource/flyway config) | `AbstractRepository`, `BaseEntity` — nunca SQL nativo fora de `impl` |
| **Quartz** | `bootstrap` / módulo `scheduling` dedicado (futuro) | `SchedulingPort` / `JobScheduler` interface em `api/`, impl em `impl/` |
| **Redis (cache)** | `bootstrap` + `commons/impl` (CacheConfig) | `CachePort` / Spring `CacheManager` abstraído; nunca `RedisTemplate` direto em `api/` |
| **Solr (índice docs)** | `search` bounded context (futuro) | `DocumentIndexer` / `SearchPort` em `api/`; `Solr*` só em `impl/` |
| **RabbitMQ** | `bootstrap` (AMQP config) + `notification/processing` contexts | `DomainEventPublisher` / `EventBus` interface em `api/`; `RabbitTemplate` só em `impl/` |

Regras:
- `api/` = puro Java + Spring interfaces — zero dependência de `org.quartz.*`, `redis.*`, `solr.*`, `amqp.*`.
- `impl/` detém adapters/clients + `@Configuration` de infra.
- Domain events (`DocumentCreated`, `ContentProcessingRequested`, etc.) desacoplam módulos — publicar via interface, consumir via listener em `impl/`.

## Domain Module (`api/`)

### Entidades (JPA — apenas referência, entidade real fica em `impl/`)

- Domain em `api/` estende `BaseDomain` (fornece `id: UUID`, `createdAt: LocalDateTime`).
- Entity JPA em `impl/` estende `BaseEntity` (`@MappedSuperclass`, `id UUID @GeneratedValue`, `createAt/updateAt @PrePersist/@PreUpdate`).
- `@Entity`, `@Table(name = "table_name")`, colunas com `@Column(name = "col_name")`.
- `@Enumerated(EnumType.ORDINAL)` ou `STRING` para enums.
- `@Serial private static final long serialVersionUID`.
- **Enums em arquivos separados**: NUNCA declarar enums dentro de entidades. Cada enum em seu próprio `.java`.

### Service Interfaces

- Localizadas em `{modulo}/api/src/main/java/br/com/fusionlf/ecm/{modulo}/api/service/`
- Nome: `{Entidade}Service` (ex: `CompanyService`, `DocumentService`)
- Métodos lançam `BaseException`, retornam domain/VOs (nunca entities)

### VOs (Value Objects)

- Localizados em `{modulo}/api/src/main/java/br/com/fusionlf/ecm/{modulo}/api/domain/` ou `/vo/`
- Exemplos Atlas ECM: `Document`, `Email`, `Phone`, `Address`, `DocumentType`
- Records com validação no compact constructor (lançam `DomainException`); factories `of()` quando inferência necessária

### Converters

- Localizados em `{modulo}/api/src/main/java/.../converter/` ou `{modulo}/impl/.../mapper/`
- Classe com construtor privado, método estático `of()` ou `getInstance()` retornando nova instância
- Métodos: `toEntity(domain)`, `toDomain(entity)` — manual, NUNCA MapStruct

### Specifications

- Localizados em `{modulo}/api/src/main/java/.../specification/`
- Estendem `TaskFlowSpecification<T, F extends FilterPageParam<T>>` (renomear para `AtlasEcmSpecification` quando scaffoldar)
- Implementam `createFilter(F filter)` retornando `Specification<T>`

### Exceções de Domínio

- Localizadas em `{modulo}/api/src/main/java/.../exceptions/`
- Estendem `BaseException` (permite `httpStatus` customizado)
- Ex: `CompanyException`, `DocumentException`

## Implementation Module (`impl/`)

### Services

- `@Service`, implementam interface do `api/`
- Nome: `{Entidade}ServiceImpl`
- Injeção por construtor (sem `@Autowired`)
- `@Transactional(REQUIRED)` em escrita, `SUPPORTS`/`NOT_SUPPORTED` em leitura
- **Atlas ECM (ACL, ADR-020):** exceção limitada e registrada ao `SUPPORTS` de leitura — as cinco entradas de projeção multi-window (`FolderServiceImpl.filter`/`children`/`tree`/`documentsInFolder` e `DocumentServiceImpl.filter`) usam `@Transactional(propagation = REQUIRED, readOnly = true, isolation = REPEATABLE_READ)`, para que todas as janelas de candidatos leiam um snapshot MVCC único e o total pós-filtro seja exato. Duplicata de `id` entre janelas, estouro de budget (10 janelas/1.000 candidatos), deadline estourado e falha de query falham fechados em 503 genérico, sem página nem total parcial. Todas as demais leituras seguem `SUPPORTS`; propagar `REPEATABLE_READ` além dessas cinco entradas exige SPEC nova (desvio DEV-06)
- `try-catch`: `catch (BaseException e) throw e`, `catch (Exception e) throw new DomainException(...)` + log SLF4J
- Logger: `private static final Logger log = LoggerFactory.getLogger(...)`

### Repositories

Dois padrões coexistem:

1. **Custom** (`AbstractRepository<Entity, UUID>`): métodos com JPQL parametrizada via `entityManager`
2. **Spring Data JPA**: `JpaRepository<Entity, UUID>` + `JpaSpecificationExecutor` para Specifications

### Infra Adapters (Quartz / Redis / Solr / RabbitMQ)

- Cada adapter em `{modulo}/impl/src/main/java/.../infra/{quartz|cache|search|messaging}/`
- `@Configuration` + `@Bean` só em `impl/` ou `bootstrap`
- Quartz: `JobDetail`/`Trigger` via `SchedulerFactoryBean`; nunca agendamento direto em service de domínio — chamar `SchedulingPort.schedule(...)`
- Redis: `CacheManager` / `RedisTemplate` config central; usar `@Cacheable` com abstração, chaves com prefixo `atlas:{tenantId}:...`
- Solr: `SolrClient` config + `DocumentIndexerImpl`; indexação assíncrona via evento `DocumentIndexed` → listener → Solr
- RabbitMQ: `RabbitTemplate` + `MessageConverter` JSON; filas `durable`, consumers idempotentes, `publisher confirms`

### Controller (`web/`)

- `@RestController`, `@RequestMapping(RestPath.V1 + "/resource")`
- `@Tag(name = "...")`, `@SecurityRequirement(name = "Authorization")`
- `@HasPermission("PERMISSION_NAME")` em cada método
- Helpers `AbstractController`: `buildSuccessResponse` → 200, `buildSuccessResponseNoContent` → 204, `buildSuccessResponseCreated` → 201
- `@Operation`, `@ApiResponses` para OpenAPI; DTOs validados com `@Valid`

### DTOs

- Localizados em `{modulo}/web/src/main/java/.../dto/` (ou `web/internal`)
- Input/Response separados: `{Entidade}SaveDTO`/`{Entidade}ResponseDTO`
- POJOs com getters/setters manuais, `@Valid` + Bean Validation

### Mappers (Controller ↔ Service)

- Localizados em `{modulo}/web/.../mapper/`
- Construtor privado, `of()` estático, métodos `toDomain(InputDTO)`, `toResponseDTO(domain)`

## Exception Handling

- `ControllerExceptionHandler` (`@RestControllerAdvice`) em `commons`
- `BaseException` → `httpStatus` customizado
- `ValidationError` → 406, `ObjectNotFoundException` → 400, `AuthenticateException` → 403, `TokenException` → 401
- `MethodArgumentNotValidException` → 406 com lista de campos

## Pacotes

- `br.com.fusionlf.ecm.{modulo}.api.{domain|service|vo|exceptions|specification|converter}`
- `br.com.fusionlf.ecm.{modulo}.impl.{service|repository|infra|entity|mapper}`  (nota: `company/impl` ainda com typo legado `br.com.funcionlf.atlas.ecm.impl` — verificar import)
- `br.com.fusionlf.ecm.{modulo}.web.{controller|dto|mapper}`

## Dependências entre Módulos

- `api/` depende só de `commons/api`
- `impl/` depende de `api/` do mesmo módulo + `api/` de outros + `commons/impl`
- `web/` depende de `api/` do mesmo módulo
- `bootstrap` agrega todos os módulos (adicionar novo contexto lá)
- `integration-test/` (quando criado) depende de `bootstrap`
- Evitar ciclos; `commons` é único shared kernel


## Leitura de sujeito com escopo (anti-oracle ACL — ADR-021)

- `CompanyUserService#findByIdAndCompanyId` e `GroupService#findByIdAndCompany` usam lookup `id AND company_id`; **ausência é `Optional` vazio** (nunca exceção). Não recebem `CompanyContext` e não têm `try/catch` — ausência é resposta normal, não erro.
- Proibido materializar o domínio completo (`CompanyUser`, com PII) só para responder "existe?": quando o consumidor só precisa do booleano, usar `existsByIdAndCompanyId` / `existsByIdAndCompany` (JPQL parametrizado, `EXISTS`/`count(1) > 0`, sem concatenação).

## Baseline de raiz e área pessoal (ADR-024 / ADR-022 rev.3)
- **Grant de sistema `ROOT_BASELINE`** é **node-local**: `NodePermissionResolver.maxFor` só o considera quando `node.id == chain.targetId()`. Nunca propaga por herança. `EVERYONE` de cliente na raiz é recusado (422).
- **Porta invertida** `PersonalNodeAwareness` (`access-control/api`, impl em `document/impl`) — walk-up `isWithinPersonalArea` + `ownerOf: Optional<UUID>`. `access-control` não importa `document/impl`.
- **Veto server-side** (dono-only) no `replaceAll`/`setInheritance`/`deleteGrant`/`move`; não-dono ⇒ 404 anti-oracle; dono concedendo a terceiro ⇒ 403.

## Default do estágio do L1 (ADR-001, onda 0)

- **Default de produto**: `atlas.acl.l1.stage` = `B` — congelado em
  `backend/bootstrap/src/main/resources/application.properties:26` como
  `atlas.acl.l1.stage=${ATLAS_ACL_L1_STAGE:B}`. O fallback inline do `@Value` em
  `PermissionCatalog` **permanece `:A`** (defesa em profundidade no lado da negação).
- **Alcance fechado**: o estágio controla **exatamente três** códigos do catálogo —
  `FOLDER_WRITE`, `FOLDER_MOVE`, `DOCUMENT_WRITE` (helper `withMember` em `buildCatalog`).
  Nenhum outro código dos 27 depende do estágio; deletes, publish/version-restore, `GROUP_*`,
  `USER_*`, `COMPANY_WRITE` e `TYPE_*` seguem admin-only em qualquer estágio, e o nível `MANAGE`
  do L2 (que **não** é código do catálogo) segue exclusivo de admin.
  **Alcance efetivo (declarado, ADR-001 + onda 0)**: os mesmos três códigos guardam também as
  **6 rotas de gestão de grants** (`PUT`/`DELETE` de `/internal/{folders,documents}/{id}/permissions`
  e `…/permissions/inheritance`); com o default `B` a barreira L1 desaparece nessas rotas e a
  decisão passa a ser **só** do L2 `MANAGE` — alcançável pelo membro **onde ele já tem `MANAGE`**
  (posse do nó criado ou concessão de admin). Nenhum **código do catálogo** concede `MANAGE` (o nível 4 só é gravável por quem já o detém no nó); os vetos de área
  pessoal (403/404/422) continuam nos dois estágios.
  **Adicionar um quarto código sensível ao estágio exige novo ADR** (e, para repor o L1 na frente
  das 6 rotas de gestão, um código novo — também ADR novo).
- **Valor inválido** (ou ausente/`null`) resolve para `A` — o lado restritivo. Fail-closed
  preservado: código de permissão **desconhecido** ⇒ **403** em `A` e em `B`
  (`PermissionInterceptor` + `isKnownCode`).
- **Rollback**: definir `ATLAS_ACL_L1_STAGE=A` no ambiente do deploy **e reiniciar**. Não há
  deploy de código (o artefato é o mesmo) e **não** é hot-swap: o estágio é resolvido uma vez por
  contexto, no construtor do `PermissionCatalog`. **Não** existe rollback por tenant.
- **Observabilidade**: uma linha de log `INFO` por boot, emitida pelo `PermissionCatalog`,
  declarando o estágio resolvido e o nome da propriedade. Expor o estágio por endpoint/actuator
  é **proibido** por esta decisão.
