# BUG — B6.2: ancestorChain cross-type, anti-oracle requireManage, precedência 422 antes de requireManage

> Bugfix B6.1-fix + B6.2 review. Fases B1 (análise) + B2 (implementação TDD) concluídas neste artefato.

## Bug

Quatro defeitos no gate L2 de escrita de ACL (`access-control`), todos publicados pela revisão
B6.2:

1. **CRÍTICO — `ancestorChain` consulta `inheritPermissions` com o tipo do alvo, não do
   ancestral.** Toda escrita/leitura de ACL sobre `DOCUMENT` responde **404 indevido**.
2. **Anti-oracle quebrado em `requireManage`:** nível efetivo nulo (ou abaixo de `READ`)
   responde **403**, expondo que o recurso existe; a regra é 404 genérico.
3. **Precedência quebrada:** `NodePermissionWebMapper` lança **422 semântico antes** de
   `requireManage`, então um payload não canônico vaza 422/422 em vez de 404/403.
4. **Máscara de teste:** `NodePermissionIT` injeta um `TestReader` `@Primary` que zera a cadeia de
   ancestrais e o `inherit` real, escondendo o defeito 1.

## Causa raiz

### 1. `ancestorChain` cross-type (CRÍTICO)

`backend/access-control/impl/src/main/java/br/com/fusionlf/ecm/accesscontrol/impl/service/AclManageGuard.java:70-83`

```java
public List<PathNode> ancestorChain(UUID companyId, ResourceType type, UUID resourceId) {
    List<UUID> ancestors = inheritanceReader.ancestorIds(companyId, type, resourceId);
    ...
    chain.add(new PathNode(id, i + 1, inheritanceReader.inheritPermissions(companyId, type, id)));
    //                                                                                  ^^^^
    //                       type = DOCUMENT, mas id = FOLDER (ancestral)
}
```

O reader real resolve o ancestral no agregado errado:

- `document/impl/.../acl/DocumentNodeInheritanceReader.java:48-56` → `type == DOCUMENT` →
  `assembler.documentInherit(folderId, companyId)`
- `document/impl/.../acl/AclContextAssembler.java:96-100` →
  `documentRepository.findActiveByIdAndCompany(folderId, ...)` → vazio →
  `TenantResourceNotFoundException("Resource not found")` → **404**

Alcance real: `AclManageGuard.requireManage` é chamado por
`PermissionApplicationServiceImpl.replaceAll:137` e `deleteGrant:192` (P6/P8) e por
`NodeGrantServiceImpl.list:90` (P5) e `setInheritance:134` (P7). **As quatro rotas de
`DOCUMENT` respondem 404**, inclusive o `GET` de lista e o `PUT` de herança que não escrevem
grant nenhum.

Segunda ocorrência do mesmo defeito: `NodeGrantServiceImpl.setInheritance:140-144` resolve o
**pai** de um `DOCUMENT` e o carrega com `type = DOCUMENT`
(`permissionService.load(subject, type, parentId, ...)` e
`manageGuard.ancestorChain(companyId, type, parentId)`) — o pai é `FOLDER`.

Por que os testes não pegaram: `NodePermissionIT` declara
`@TestConfiguration @Primary TestReader` (`NodePermissionIT.java:59-66`). O `TestReader`
devolve `List.of()` para qualquer chave não semeada e `true` para qualquer flag, então
`ancestorChain` nunca recebia um ancestral e a chamada com tipo errado nunca acontecia.

### 2. Anti-oracle em `requireManage`

`AclManageGuard.java:55-67`

```java
if (effective != null && ... isAtLeast(MANAGE)) return;
if (repository.existsInOtherCompany(...)) throw new TenantResourceNotFoundException(...);
throw new NodeAccessDeniedException();   // 403 mesmo com level == null
```

`NodePermissionResolver.resolve:55-57` devolve `new EffectivePermission(null, false, null)`
quando nenhum grant casa, então **nó sem `READ` (ou inexistente) responde 403**. A regra
RN-11/anti-oracle exige: sem `READ` confirmado → 404 genérico; `READ` confirmado e `< MANAGE`
→ 403; cross-tenant → 404.

### 3. Precedência 422 antes de `requireManage`

`access-control/web/internal/.../mapper/NodePermissionWebMapper.java:57`
`rejectLegacyLevelShape(items)` lança `AclSemanticException(NON_CANONICAL_PAYLOAD)` **dentro do
mapper**, ou seja antes de `PermissionEndpointSupport.replace:67` delegar ao serviço — logo
antes de `requireManage` (404/403). Payload não canônico sobre recurso inexistente/cross-tenant
responde 422 e confirma a existência do endpoint. `AclHttpContractIT.whenLegacyShape_then422`
só cobria o caso do ator com `MANAGE`, por isso o defeito passou.

### 4. Máscara de teste

`NodePermissionIT:59-103` — `TestReader` `@Primary` com default permissivo. Documentado nesta
correção como **fixture de teste**, não como reader de produção; o IT real de `DOCUMENT` passa a
usar `DocumentNodeInheritanceReader`.

## Solução

| # | Arquivo | Mudança |
|---|---------|---------|
| 1 | `access-control/api/.../service/NodeInheritanceReader.java` | `default ResourceType ancestorType(ResourceType targetType)` — o tipo de um ancestral. `FOLDER` para `FOLDER` e para `DOCUMENT` (toda pasta é ancestral de documento; nenhum outro tipo de nó existe na árvore). Knowledge no reader, que é a fronteira que conhece a árvore. |
| 2 | `access-control/impl/.../service/AclManageGuard.java` | `ancestorChain` lê a flag de cada ancestral com `inheritanceReader.ancestorType(type)`; expõe `ancestorType(type)`. `requireManage` reordena: sem `READ` (ou `effective == null`/level nulo) ou cross-tenant → `TenantResourceNotFoundException("Resource not found")`; `READ` confirmado e `< MANAGE` → `NodeAccessDeniedException`. |
| 3 | `access-control/impl/.../service/NodeGrantServiceImpl.java` | `setInheritance` carrega o pai com o **tipo do ancestral** (2 linhas). Sem isso o P7 de `DOCUMENT` continua 404. |
| 4 | `access-control/api/.../domain/PermissionReplaceCommand.java` | componente `boolean nonCanonicalShape` + construtor compatível de 8 argumentos (nenhum call site existente quebra). Necessário: sem um marcador no comando o serviço não distingue "shape legado" de "`permissions: []`" (que segue 400 estrutural), e um payload misto (`permissions` + `level`) voltaria a ser aceito — autorização obtida por acidente, proibido pelo ADR-018 C1. |
| 5 | `access-control/impl/.../service/PermissionApplicationServiceImpl.java` | `requireStructuralGrants` não transforma capacidade vazia de shape não canônico em 400; `semanticViolation` devolve `ACL_NON_CANONICAL_PAYLOAD` **primeiro**, executado dentro de `rejectSemanticViolations`, ou seja depois de `requireManage` (404/403) e antes de `409`. |
| 6 | `access-control/web/internal/.../mapper/NodePermissionWebMapper.java` | deixa de lançar 422; marca `nonCanonicalShape` no comando. Mantém 400 estrutural (grant sem representação de capacidade, `idempotencyKey` ausente, `subjectType` nulo). |
| 7 | `backend/bootstrap/.../it/accesscontrol/DocumentAclRealReaderIT.java` (novo) | IT com o `DocumentNodeInheritanceReader` real, sem `@Primary`: P5 list, P6 replace, P7 inheritance, P8 delete de `DOCUMENT`; root/parent chain e `MANAGE` herdado; nenhum 404 indevido. |
| 8 | `access-control/impl/src/test/.../service/AclManageGuardTest.java` (novo) | matriz do guard: tipo do ancestral, anti-oracle 404/403, cross-tenant, anti-PII. |
| 9 | testes existentes | `NodePermissionWebMapperTest`, `PermissionApplicationServiceImplTest`, `AclHttpContractIT`, `NodePermissionIT` ajustados à precedência e ao anti-oracle novos. |

## Testes

**Unitários**
- `AclManageGuardTest` (novo): ancestral de `DOCUMENT` lido como `FOLDER` (nunca `DOCUMENT`);
  `FOLDER` continua `FOLDER`; `effective == null` → 404; `level == null` → 404; `READ` →
  403; `WRITE`/`DELETE` → 403; `MANAGE` → passa; cross-tenant com `READ` → 404; mensagem 404
  genérica sem UUID/path/PII; `subjectOf` com `companyId`/`actor` nulos → 404.
- `PermissionApplicationServiceImplTest`: shape não canônico → 422 `NON_CANONICAL_PAYLOAD`
  com `REJECTED` audit-only e zero grant; **depois** de `requireManage` (403 do guard domina);
  `permissions: []` continua 400 estrutural sem interação com repositório.
- `NodePermissionWebMapperTest`: o mapper **não** lança 422; marca o comando; 400 estrutural
  intacto; shape misto continua sinalizado (nunca convertido em autorização).

**Integração** (`*IT`, Testcontainers PostgreSQL real, `DocumentNodeInheritanceReader` real)
- `DocumentAclRealReaderIT`: P5/P6/P7/P8 de `DOCUMENT` com cadeia real `DOCUMENT → FOLDER →
  ROOT`; `MANAGE` herdado do root (sem grant próprio no documento) responde 200; P7
  `inherit=false` responde 200 e persiste; P8 remove e devolve 204; `DOCUMENT` inexistente e
  cross-tenant → 404 idêntico ao de um documento sem `READ`; membro com `READ` e `< MANAGE` →
  403.
- `AclHttpContractIT`: 404 genérico no lugar de 403 para nó sem `READ`; 422 não canônico
  precedido por 404/403.
- `NodePermissionIT`: `TestReader` documentado como fixture; casos de 403 passam a ter `READ`
  real semeado.

## Riscos

| Risco | Mitigação |
|-------|-----------|
| `404` no lugar de `403` quebra clientes que distinguiam "sem acesso" de "inexistente" | É a intenção do anti-oracle (RN-11); clientes devem tratar 403 como "existe e você tem leitura"; testes atualizados e documentados. |
| `ancestorType` fixo em `FOLDER` | `ResourceType` só tem `FOLDER` e `DOCUMENT` e a árvore é pasta→documento; um novo tipo de nó tem que estender o reader (fail-closed por default: `null` → snapshot inválido → 503). |
| Novo componente no record `PermissionReplaceCommand` | Construtor de 8 argumentos preserva todos os call sites; nenhum outro chamador existe além dos mapeados no repositório. |
| 422 de shape não canônico agora grava `REJECTED` | Consistente com ADR-018 (todo 422 é audit-only) e com os 422 já persistidos pelo caminho de capabilities; zero grant. |
| Regressão em `NodeGrantServiceImpl` (fora do escopo declarado) | Mudança mínima de 2 linhas, necessária ao critério de aceite P7; documentada aqui. |

## Execução (2026-09-25)

### Prova do bug (TDD vermelho, leitor real)

`DocumentAclRealReaderIT` com `AclManageGuard.ancestorChain` usando `type` (o tipo do alvo) no lugar
de `inheritanceReader.ancestorType(type)`:

```
Tests run: 14, Failures: 11   -> todas as rotas de DOCUMENT respondem 404
whenListDocument_then200ThroughRealChain        200 esperado, 404
whenReplaceDocument_then200WithInheritedManage  200 esperado, 404
whenReplaceNestedDocument_then200               200 esperado, 404
whenBreakDocumentInheritance_then200           200 esperado, 404
whenBreakNestedDocumentInheritance_then200     200 esperado, 404
whenBreakWithoutManageOnParent_then403         403 esperado, 404
whenDeleteDocumentGrant_then204                204 esperado, 404
whenReadWithoutManage_then403                  403 esperado, 404
whenNonCanonicalShapeWithManage_then422        422 esperado, 404
whenNonCanonicalShapeWithReadOnly_then403      403 esperado, 404
```

Com a correção: `Tests run: 14, Failures: 0`.

### Efeito colateral descoberto durante a correção

`CanonicalAclFingerprint.normalizePermissions` lançava `IllegalArgumentException` para conjunto de
capabilities vazio. Um comando não canônico (shape legado) chega ao serviço com capabilities vazias
e, sem a correção, a `AuditUnavailableException` devolvia **503** em vez de **422**. A variante
leniente (`fingerprintForRejectedRequest`, ADR-018 §6.3.3) agora representa o conjunto vazio como a
forma canônica do shape não canônico; a variante estrita continua recusando-o.

### Comportamento discovered e documentado (não alterado)

`PUT /internal/{folders,documents}/{id}/permissions/inheritance` com `inherit=false` fecha a cadeia
no próprio documento. Se o ator tinha `MANAGE` **apenas por herança**, a mutação é autorizada e
aplicada, mas a resposta re-resolve `MANAGE` no documento já fechado e responde **404** anti-oracle.
É fail-closed e está pinado por
`DocumentAclRealReaderIT.whenBreakInheritanceWithoutOwnManage_thenActorIsLockedOutAfterTheChange`.
Requer um grant próprio de `MANAGE` para o ator manter o acesso depois do break — o cenário normal
de quem administra a ACL do nó.

### Resultado das suítes

| Suíte | Comando | Resultado |
|-------|---------|-----------|
| Unit do reator | `mvn clean install -Dintegration.test.skip=false -Pintegration` | **717 testes, 0 falhas, 0 erros** |
| IT (Failsafe, Testcontainers PG16) | idem | **428 testes, 0 falhas, 0 erros** |
| `DocumentAclRealReaderIT` | `-Dit.test=DocumentAclRealReaderIT` | 14/14 |
| `AclHttpContractIT` | `-Dit.test=AclHttpContractIT` | 25/25 |
| `NodePermissionIT` | `-Dit.test=NodePermissionIT` | 15/15 |
| Gate entidade×migration | `SchemaAlignmentTest` | 5/5 |
| Flyway | `AclMigrationReversalIT` (≥23 aplicadas, 0 falhas) | 16/16 |
| Banco principal | `atlas_ecm` em `:5432` | intacto — 19 linhas em `flyway_schema_history`, última `20260912008`, nenhuma tabela de audit criada; os IT rodam em container efêmero |
| Ports | `:8080` livre; `:5173` pertence a outro projeto (`hive/frontend`, iniciado 16:49, não é desta sessão) | sem processo órfão criado por esta execução |

Nenhuma migration nova foi criada (nenhuma coluna nova), logo o gate de Flyway segue 23/23.

