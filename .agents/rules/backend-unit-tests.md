# Backend Unit Tests (MANDATORY)

Regras para testes unitários no backend Atlas ECM.

## Stack

- JUnit 5 (`@Test`, `@ExtendWith(MockitoExtension.class)`)
- Mockito (`@Mock`, `@InjectMocks`, `doReturn`/`when`, `verify`, `ArgumentCaptor`)
- AssertJ (preferencial) ou JUnit assertions (`assertEquals`, `assertNotNull`, `assertThrows`)
- Sem Lombok (proibido no projeto)

## Obrigatório

- **Service Layer**: todo `*ServiceImpl.java` DEVE ter teste unitário no mesmo módulo (`impl/src/test/java/`)
- Testes para: fluxo principal (happy path), fluxos de erro (entidade não encontrada, exceção de banco), edge cases
- **Fakes** em `src/test/java/.../fake/` package (classes como `CompanyFake`, `DocumentFake`) com métodos estáticos `fake()` e `fakeVO()` / `fakeDomain()`
- **Converters/Mappers**: classes com `*Mapper` / `*Converter` — testar unitariamente via `Mapper.of()` / `Mapper.getInstance()` — nunca mockar
- **Validators** e **VOs** (ex: `Document`, `Email`): invariantes e validações
- **Infra adapters** (Quartz/Redis/Solr/RabbitMQ): mockar `Scheduler`, `RedisTemplate`, `SolrClient`, `RabbitTemplate` — nunca subir infra real em unit

## Proibido

- Repository layer — testado via integração
- Controllers/REST layer — testado via integração (`*IT.java`)
- `@SpringBootTest` — apenas testes de integração
- `@WebMvcTest` — proibido, controllers vão para integração
- H2 / banco de dados em memória — mocks isolam a lógica
- `Thread.sleep()` — usar Awaitility se necessário
- Lombok em qualquer lugar
- Subir Redis/Solr/RabbitMQ/Quartz em unit — usar mocks

## Naming Convention

- `when{Action}_then{Expected}` (camelCase)
- Ex: `whenCompanyCreate_thenReturnSuccess`, `whenFindById_thenThrowNotFound`

## Padrão de Implementação

```java
@ExtendWith(MockitoExtension.class)
class CompanyServiceImplTest {

    @Mock
    private CompanyRepository repository;
    @Mock
    private TenantService tenantService;
    @InjectMocks
    private CompanyServiceImpl service;

    @Test
    void whenCompanyCreate_thenReturnSuccess() {
        // Arrange
        Company toSave = CompanyFake.fake();
        CompanyEntity toReturn = CompanyFake.fakeEntity();
        doReturn(toReturn).when(repository).save(any(CompanyEntity.class));

        // Act
        Company result = service.create(toSave);

        // Assert
        assertNotNull(result);
        assertEquals(toReturn.getId(), result.getId());
        verify(repository).save(any(CompanyEntity.class));
    }

    @Test
    void whenCompanyCreate_thenThrowWhenRepositoryFails() {
        doThrow(new RuntimeException("DB error")).when(repository).save(any());

        assertThatThrownBy(() -> service.create(CompanyFake.fake()))
            .isInstanceOf(CompanyException.class);
    }
}
```

## Localização

- `backend/{modulo}/impl/src/test/java/br/com/fusionlf/ecm/{modulo}/impl/service/`
- Fakes: `backend/{modulo}/impl/src/test/java/br/com/fusionlf/ecm/{modulo}/fake/`
- Legado `br.com.systec.taskflow.*` / `Task*Fake` — não usar como referência para Atlas ECM

## Execução

```bash
# Todos os testes unitários
mvn test

# Módulo específico
mvn test -pl company/impl -am

# Classe específica
mvn test -pl company/impl -am -Dtest=CompanyServiceImplTest
```

## AssertJ Preferências

- `assertThatThrownBy(...).isInstanceOf(...)` para exceções
- `assertThat(collection).isNotEmpty()` para coleções
- `assertThat(collection).hasSize(N)` para tamanho

## Cobertura

- Service: 80% mínima
- Domain (converters, models, VOs): 90% mínima
