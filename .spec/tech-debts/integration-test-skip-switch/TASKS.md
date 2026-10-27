# Tech Debt — `integration.test.skip` é SWITCH MORTO (Atlas ECM)

> Origem: ciclo `l1-stage-b-default`, item de engenharia **EN-04 / FU-ROADMAP-07** (onda 0).
> Classificação: **P3** (não bloqueia; corrige a *prosa*, não o build).
> Dono: orquestrador. Sem dono declarado, o item fica como débito aberto (H2.3).

## O fato (medido, não deduzido)

- `backend/pom.xml` define a propriedade `<integration.test.skip>true</integration.test.skip>`
  no `<properties>` do reactor root.
- A propriedade é consumida **em um único lugar**: `<skipITs>${integration.test.skip}</skipITs>`
  **dentro do profile `integration`** (`backend/pom.xml`, bloco `<profile><id>integration</id>`).
  **Fora** do profile, nenhum `<skipITs>` é definido — nem no reactor root, nem em
  `bootstrap/pom.xml` (o `maven-failsafe-plugin` de lá tem só `forkCount`/`reuseForks`/
  `systemPropertyVariables`).
- Consequência 1 — **o valor `true` é inerte**: `skipITs` fica no default do plugin
  (`false`), logo os `*IT.java` **rodam** no build padrão. O `true` só seria lido se o
  profile `integration` **não** estivesse ativo e o `<skipITs>` fosse lido de fora — o que
  não acontece.
- Consequência 2 — **`-Pintegration` é no-op quanto aos ITs**: o profile fixa
  `integration.test.skip=false` ⇒ `skipITs=false` ⇒ **o mesmo valor** do default.
- Consequência 3 — **`-Dintegration.test.skip=false` é no-op**: sem o profile, a propriedade
  **não tem consumidor** ⇒ a linha de comando não muda nada.
- Confirmação mecânica (sem BUILD): `mvn help:effective-pom -pl bootstrap` mostra o
  `maven-failsafe-plugin` 3.5.6 com `<executions>` `integration-test` + `verify` (binding
  padrão do lifecycle `jar`) e **sem** `<skipITs>`.
- Confirmação por execução: `mvn clean install` **sem** `-Pintegration` e **sem**
  `-Dintegration.test.skip=false` executa a camada de integração (Failsafe) — ver a
  medição registrada em `.agents/rules/harness-config.md` § "Camada de integração".

## Por que é dívida e não só "documentação"

A combinação de (a) uma propriedade que **parece** desligar os ITs e (b) um profile que
**parece** ligá-los produz a inversão que quase entrou na prosa: afirmar que a camada de
integração ficava **fora** da contraprova selada. A chave `integration.test.skip=true` no
`<properties>` do reactor root é **enquanto isso o sinal mais forte** da leitura errada.
Manter a chave com valor oposto ao efeito real é um **mapa do tesouro** para o próximo
leitor (e para quem tentar desligar os ITs "com o interruptor" e **não** desligar nada).

## P3 — corre a chave, não o comportamento

- [ ] **TD-01 — Remover a chave morta `integration.test.skip` do `<properties>` do reactor
      root** (`backend/pom.xml`), ou renomeá-la para algo que não prometa desligar ITs
      (ex.: `integration.test.skipITs`, consumida **dentro** de um `<skipITs>` no
      `<pluginManagement>` do reactor root, para que o valor valha em qualquer build).
      **Aceite**: `mvn help:effective-pom -pl bootstrap | grep -A3 skipITs` mostra o valor
      efetivo **e** `grep -rn "integration.test.skip" backend --include=pom.xml` retorna
      **no máximo 1** ocorrência, coerente com o efeito real;
      `mvn clean install` (sem profile) continua executando os ITs
      (`ls backend/bootstrap/target/failsafe-reports/*.xml | wc -l` > 0).
- [ ] **TD-02 — Se a chave for removida, remover também o profile `integration`** (ou
      reescrevê-lo como *alias* honesto de "sem skip"), e atualizar
      `.agents/rules/backend-integration-tests.md` (bloco "Execução") e o bloco de comandos
      de `workflow-rules.md` §5 Anexo A. **Aceite**: nenhum documento do repo manda
      `-Pintegration` como se ele **habilitasse** a integração — `grep -rn "Pintegration"
      .agents/rules/ AGENTS.md` mostra apenas menções que dizem que é **no-op** ou
      **alias**.
- [ ] **TD-03 — `DocumentTypeSecurityIT` não roda no build padrão**: o módulo
      `backend/metadata/web/internal` **não** declara `maven-failsafe-plugin` (só
      `bootstrap/pom.xml` e o profile `integration` declaram) e o Surefire do reactor exclui
      `**/*IT.java` ⇒ aquela classe só roda com `-Pintegration`. **Aceite** (escolha a fazer):
      (a) declarar `maven-failsafe-plugin` no módulo (sem `<skipITs>`) para o IT passar a rodar
      no `install`; ou (b) mover a classe para `bootstrap/src/test` (onde já há base
      `AbstractIT`); ou (c) aceitar explicitamente e documentar. Medido: `find backend -name
      '*IT.java' -path '*/src/test/*' | wc -l` ⇒ 106 classes, das quais **104** rodam no build
      padrão (`ls backend/bootstrap/target/failsafe-reports/*.txt | wc -l` ⇒ 104) — a diferença
      é esta classe + a base abstrata `AbstractIT`.

## O que **não** é dívida (registrado para não virar tarefa)

- O **comando selado** (`harness.config.json` → `commands.suiteFull` = `mvn clean install`)
  **inclui** a camada de integração. Não há lacuna de integração a corrigir, e
  `harness.config.json` **não** deve ser alterado por causa disto.
- O **perfil `integration`** não é o caminho da CI deste repo: o caminho é o binding
  padrão do Failsafe. O profile é, no máximo, um **alias** do default.

## Regra H2.3

P3 — não bloqueia a próxima feature. Resolver junto com a próxima alteração de build
(todo mexer no `<properties>` do reactor root). Até lá, a prosa deste repo já declara o
estado real (fato medido), então a dívida é de **clareza**, não de comportamento.
