# SPEC: SDD Orchestrator Enhancement

## Contexto

O orquestrador SDD do Atlas ECM falha frequentemente, especialmente no frontend. Causas identificadas:
1. Sem feedback estruturado pós-fase (agente declara "done" sem provar)
2. Sem dashboard de progresso de features
3. Sem validação de traceability (specs vs código)
4. `workflow-state.json` manual e incompleto

## Solução

Adotar padrões do `sdd-skill` (GitHub Spec-Kit) e integrar com setup existente.

## Requisitos Funcionais

### RF-01: 10-Point Summary Template
- Após CADA comando SDD (proposal/spec/plan/tasks/verify), gerar resumo estruturado
- Template: Key Decisions → What Was Generated → Items to Review → Watch Out For → Next Steps → Feature Status
- Obrigatório para orquestrador; opcional para developer-engineer

### RF-02: Feature Status Dashboard
- Dashboard automático baseado em `workflow-state.json`
- Progress bar: Specified(20%) → Planned(40%) → Tasked(60%) → InProgress(80%) → Complete(100%)
- Dependency tracking entre features
- Status brief em todo summary; dashboard detalhado sob demanda

### RF-03: Natural Language Feature Management
- Comandos: "Add feature X", "Move Y before Z", "Show status", "What blocks X?"
- Orquestrador detecta e processa automaticamente
- Atualiza `workflow-state.json` e mostra dashboard atualizado

### RF-04: Traceability Validation
- Comando `/sdd.trace [feature]` mapeia specs → código bidirecionalmente
- Detecta: orphaned specs (documentado mas não implementado), orphaned code (implementado mas não documentado)
- Score de cobertura obrigatório antes de archive

### RF-05: Integration Planning como fase separada
- Split do PLAN atual: `generate-plan` (arquitetura) + `generate-integration` (pontos de integração)
- Para brownfield: fase obrigatória antes de tasks
- Para greenfield: fase opcional (pode ser merged com plan)

## Requisitos Não-Funcionais

### RNF-01: Compatibilidade
- Skills devem funcionar com opencode (já suportado)
- Sem dependência de `uv` ou `specify-cli` (ferramenta GitHub)
- Integrar com Brain MCP existente

### RNF-02: Performance
- Dashboard deve renderizar em <100ms
- Traceability scan máximo 30s para projetos <10k arquivos

### RNF-03: Manutenibilidade
- Templates em `.agents/skills/sdd-compiler/references/`
- Asserts em `.agents/skills/sdd-compiler/asserts/`
- Skills em `.agents/skills/`

## Fora de Escopo
- Substituir SDD Compiler atual
- Migração automática de specs existentes
- Integração com GitHub Spec-Kit CLI

## Artefatos Impactados
- `.agents/skills/sdd-compiler/SKILL.md` — adicionar modos `trace` e `integration`
- `.agents/rules/workflow-rules.md` — atualizar seção SDD
- `workflow-state.json` — schema expandido
- `.agents/skills/brain/` — novas lições SDD

## Success Criteria
- SC-01: 100% dos comandos SDD geram 10-point summary
- SC-02: Dashboard calcula progresso corretamente para features existentes
- SC-03: Traceability score >80% para features arquivadas
- SC-04: Zero falhas de integração entre novas skills e setup existente
