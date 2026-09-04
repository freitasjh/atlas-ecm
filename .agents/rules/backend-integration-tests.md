# Backend Integration Tests (MANDATORY)

Regras para testes de integração no backend Atlas ECM.

## Stack

- `@SpringBootTest(webEnvironment = RANDOM_PORT)` + `@AutoConfigureMockMvc` — MockMvc (NÃO RestAssured)
- Testcontainers: **PostgreSQL LTS (16-alpine)** obrigatório; **Redis/Solr/RabbitMQ** via Testcontainers quando o teste exercita cache/index/messaging real (senão mockar)
- JUnit 5 com `@TestMethodOrder(OrderAnnotation.class)`
- State compartilhado via `IntegrationTestUtil` estático (quando suite compartilhada)

## Obrigatório

- Todo REST controller DEVE ter `*IT.java` — validar HTTP success (200/201/204), validation (400/406), auth (401/403), tenant isolation
- **Repository Layer**: queries JPQL/`@Query`, paginação, constraints — via `@DataJpaTest` + Testcontainers PostgreSQL ou via IT completo
- **Cross-module flows**: eventos de domínio, outbox, consumers — testar contrato, não o broker (usar `RabbitListenerTestHarness` ou `TestRabbitTemplate` quando necessário)
- **Flyway migrations**: smoke test no `bootstrap` valida migrations sobem limpas
- Testes ORDENADOS quando houver dependência: login primeiro (`@Order(1)`), criação de dependências antes de consumo
- Compartilhar estado (token, IDs) via `IntegrationTestUtil` (classe com setters/getters estáticos) quando usar suite ordenada

## Estrutura

```java
@SpringBootTest
@ActiveProfiles("integration")
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class CompanyControllerIT extends AbstractIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    private static final String ENDPOINT = RestPath.V1 + "/companies";

    @Test @Order(1)
    void whenCreateCompany_thenReturnSuccess() throws Exception {
        CompanySaveDTO input = CompanyFake.fakeSaveDTO();
        MvcResult result = mockMvc.perform(post(ENDPOINT)
                .contentType(MediaType.APPLICATION_JSON_VALUE)
                .header("Authorization", "Bearer " + IntegrationTestUtil.getAccessToken())
                .content(objectMapper.writeValueAsString(input)))
            .andExpect(status().is201())
            .andReturn();
        assertThat(result.getResponse().getContentAsString()).isNotBlank();
    }
}
```

## Padrão de Autenticação

1. Login via endpoint `/v1/auth/login` em teste separado
2. Token armazenado em `IntegrationTestUtil.setAccessToken(token)`
3. Header: `Authorization: Bearer {token}`

## Base Class (padrão Atlas ECM)

```java
@ActiveProfiles("integration")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
public abstract class AbstractIT {
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");
    static { postgres.start(); }
    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
    }
}
// Para Redis/Solr/RabbitMQ quando necessário:
 // GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
 // GenericContainer<?> solr  = new GenericContainer<>("solr:9").withExposedPorts(8983);
 // GenericContainer<?> rabbit= new GenericContainer<>("rabbitmq:3-management-alpine").withExposedPorts(5672);
```

## Proibido

- H2 ou banco em memória — PostgreSQL LTS real via Testcontainers obrigatório
- `@WebMvcTest` — usar `@SpringBootTest(webEnvironment = RANDOM_PORT)`
- RestAssured — projeto usa MockMvc
- `repository.deleteAll()` para limpeza entre testes — usar `DatabaseCleaner.reset()` ou `TRUNCATE ... CASCADE`
- Testes de integração em módulos de domínio isolados — apenas em `integration-test/` ou `bootstrap/src/test` quando module ainda não tem harness

## Localização

- Preferencial: `backend/integration-test/src/test/java/br/com/fusionlf/ecm/integration/{domain}/`
- Alternativo (curto prazo): `backend/bootstrap/src/test/java/` até `integration-test` ser scaffoldado
- Organizado por domínio: `company/`, `identity/`, `document/`, `search/`, etc.

## Utilitários

- `IntegrationTestUtil`: holder estático para token, entidades criadas
- `JsonUtil` / `ObjectMapper`: helpers para JSON

## Execução

```bash
# Requer Docker rodando
mvn verify -pl integration-test -Pintegration   # quando módulo existir
mvn verify -Pintegration                         # fallback: roda ITs via Failsafe (IntegrationSuite)

# IT específico
mvn verify -Dit.test=CompanyControllerIT -Pintegration

# Build completo com ITs
mvn clean install -Dintegration.test.skip=false -Pintegration
```
