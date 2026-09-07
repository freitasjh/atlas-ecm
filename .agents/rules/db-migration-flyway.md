# Database Migrations (Flyway)

Regras para migrações de banco de dados no Atlas ECM.

## Stack

- **Flyway** (SQL migrations) + **PostgreSQL LTS** (16+)
- Migrations versionadas por domínio; Flyway roda no startup via `bootstrap`

## Localização

- Módulo por domínio: `backend/{domain}/dbupdate/src/main/resources/db/migration/` (quando domínio tem `dbupdate`; senão `backend/{domain}/impl/src/main/resources/db/migration/` temporário — migrar para `dbupdate` ao criar contexto)
- Naming: `V{YYYYMMDD}{NNN}__{description}.sql` (timestamp-based versioning)
- Exemplo: `V20260718001__create_tenant.sql`

## Configuração

```properties
# bootstrap/src/main/resources/application.properties
spring.flyway.locations=classpath:db/migration/company,classpath:db/migration/identity,classpath:db/migration/document
spring.flyway.enabled=true
spring.flyway.baseline-on-migrate=false
spring.jpa.hibernate.ddl-auto=none
```

## Ordem das Migrations (importante)

Dependências entre domínios definem a ordem dos números de versão — coordenar via prefixo `YYYYMMDD` + Flyway `locations` ordenados:

| Ordem sugerida | Domínio | Depende de |
|--------|---------|------------|
| 001 | tenant/company | (nenhuma) |
| 002 | identity (user, tenant_user, role) | company |
| 003 | organization (department, group) | identity |
| 004 | access-control (permission, acl) | identity, organization |
| 005 | document (document, version, content ref) | company, identity |
| 006 | metadata (document_type, metadata_def) | document |
| 007 | workflow | document |
| 008 | audit | todos |

> Tabela legada `user → employee → team → project → workflow → task` era do TaskFlow — não usar como referência para Atlas ECM.

## Regras para Novas Migrations

- Criar novo arquivo SQL em `backend/{domain}/dbupdate/src/main/resources/db/migration/`
- Nomear como `V{YYYYMMDD}{NNN}__{descricao}.sql`
  - `YYYYMMDD` = data atual (ex: 20260718)
  - `NNN` = sequencial de 3 dígitos (001, 002...)
- Usar `--` para comentários SQL
- NUNCA alterar migrations já executadas em produção — criar nova migration
- Migrations DEVEM ser idempotentes quando possível (`IF NOT EXISTS`)
- Toda tabela corporativa com `tenant_id UUID NOT NULL` + FK + índice; nunca expor dados cross-tenant

## Flyway Config Customizada

`FlywayConfig.java` em `bootstrap` ou `commons/impl`:

```java
@Bean(initMethod = "migrate")
public Flyway flyway(DataSource dataSource,
                     @Value("${spring.flyway.locations}") String locations,
                     @Value("${spring.flyway.baseline-on-migrate:false}") boolean baselineOnMigrate,
                     @Value("${spring.flyway.baseline-version:1}") String baselineVersion) {
    return Flyway.configure()
            .dataSource(dataSource)
            .locations(locations.split(","))
            .baselineOnMigrate(baselineOnMigrate)
            .baselineVersion(baselineVersion)
            .outOfOrder(false)
            .placeholderReplacement(false)
            .load();
}
```

## Atenção: Renomeação de Migrations

Se renomear arquivos de migration (ex: `V1__xxx.sql` → `V20260718001__xxx.sql`), o Flyway perde o rastro das versões anteriores no `flyway_schema_history`. Para desenvolvimento:

```sql
-- Limpar histórico do Flyway (apenas em dev!)
TRUNCATE TABLE flyway_schema_history;
```

Ou adicionar em `application.properties` (apenas dev):
```properties
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=0
```

## Gate entidade×migration (TD-01 — obrigatório antes de qualquer IT/Boot)

Toda entidade nova (ou coluna nova em entidade existente) exige conferência
coluna×migration **antes** de rodar IT ou subir o Boot. O gate automático é
`SchemaAlignmentTest` (`backend/bootstrap/src/test/.../bootstrap/schema/`),
executado pelo Surefire em todo `mvn test` / `mvn verify`:

- Toda `@Column(name=...)` de cada `*Entity` (company + identity, incluindo
  `BaseEntity`: `id`, `created_at`, `updated_at`) deve existir na migration
  correspondente (base `V20260903001`/`V20260903002` + amends).
- Pinos de regressão (quebraram o H3 uma vez): `company.plan`,
  `company.created_by`, `app_user.created_by`,
  `company_user_role.granted_by` + `assigned_at`.
- JSONB (`address_json`, `settings`) exige `@JdbcTypeCode(SqlTypes.JSON)`.
- Starters exigidos no `bootstrap/pom.xml`: `spring-boot-starter-data-jpa`
  + flyway (`flyway-core`/`spring-boot-flyway`); `ddl-auto=none` + `flyway.locations`
  cobrindo company e identity.

Checklist ao criar/alterar entidade:

1. Migration nova (amend `ALTER TABLE ... ADD COLUMN IF NOT EXISTS ...` —
   nunca editar migration aplicada) criada junto com a entidade.
2. `mvn test -pl bootstrap -Dtest=SchemaAlignmentTest` verde.
3. Prova por mutação em caso de dúvida: remover a coluna da migration em
   cópia local → gate deve falhar → restaurar.

## Comandos Úteis

```bash
# Flyway roda automaticamente no startup do Spring Boot
./mvnw spring-boot:run -pl bootstrap

# Validar migrations sem subir app
./mvnw flyway:validate -pl bootstrap -am
```
