# PLAN: SDD Orchestrator Enhancement

## Visão Geral

5 fases de implementação, cada uma entregando valor incremental.

## Fase 1: sdd-feedback Skill (10-Point Summary)

**Arquivos:**
- `.agents/skills/sdd-feedback/SKILL.md` — skill principal
- `.agents/skills/sdd-feedback/references/summary-template.md` — template 10 pontos

**Lógica:**
1. Detectar qual comando SDD foi executado (proposal/spec/plan/tasks/verify)
2. Ler artefato gerado
3. Extrair: decisões principais, itens gerados, itens para review, watch-outs, próximos passos
4. Formatar no template 10-point
5. Incluir feature status brief

**Integração:**
- Orquestrador invoca skill APÓS cada fase SDD
- Substitui "fase completa" por summary obrigatório
- Brain: salvar lição se summary revelar gap

## Fase 2: feature-status-dashboard Skill

**Arquivos:**
- `.agents/skills/feature-status-dashboard/SKILL.md`
- `.agents/skills/feature-status-dashboard/references/status-template.md`

**Lógica:**
1. Ler `workflow-state.json`
2. Parsear features: current, completed, upcoming, blocked
3. Calcular progresso por feature (20/40/60/80/100%)
4. Renderizar dashboard: brief (1 linha) ou detailed (full tree)
5. Detectar bloqueios de dependências

**Integração:**
- Orquestrador inclui brief status em todo 10-point summary
- Dashboard detalhado sob demanda ("show status", "what blocks X?")
- Atualizar `workflow-state.json` com campo `features` array

## Fase 3: workflow-state.json Schema Expandido

**Arquivos:**
- `workflow-state.json` — schema atualizado

**Novos campos:**
```json
{
  "features": [
    {
      "name": "feature-name",
      "status": "specified|planned|tasked|in_progress|complete",
      "progress": 20,
      "depends_on": ["other-feature"],
      "blocks": ["blocked-feature"],
      "started_at": "ISO",
      "completed_at": "ISO|null"
    }
  ],
  "feature_management": {
    "total": 5,
    "completed": 2,
    "current": "feature-name"
  }
}
```

**Migração:**
- Adicionar campos sem quebrar existentes
- Popular retroativamente se possível

## Fase 4: Traceability Asserts

**Arquivos:**
- `.agents/skills/sdd-compiler/asserts/traceability-gate.md`
- `.agents/skills/sdd-compiler/references/trace-template.md`

**Lógica:**
1. Mapear cada requisito da SPEC → tasks → código
2. Detectar: orphaned specs, orphaned code
3. Calcular score: (itens mapeados / total itens) * 100
4. Score mínimo 80% para passar gate

**Comando:** `/sdd.trace [feature]`

## Fase 5: Integração Brain + Atualização workflow-rules

**Arquivos:**
- `.agents/rules/workflow-rules.md` — seção SDD atualizada
- Brain: lições SDD salvas automaticamente

**Lógica:**
1. Após cada 10-point summary, brain_store com lição se relevante
2. Após archive, brain_store com resumo da feature
3. Atualizar workflow-rules.md seção 3 (SDD) com novos comandos
4. Documentar triggers naturais ("add feature", "show status", etc.)

## Ordem de Execução

```
Fase 1 → Fase 2 → Fase 3 → Fase 4 → Fase 5
  ↓         ↓         ↓         ↓         ↓
Summary  Dashboard  Schema  Traceability Brain
```

Cada fase é independente e pode ser testada isoladamente.

## Estimativa

| Fase | Esforço | Valor |
|------|---------|-------|
| Fase 1 | 30min | ALTO — elimina "done sem provar" |
| Fase 2 | 30min | ALTO — visibilidade real |
| Fase 3 | 15min | MÉDIO — foundation para Fase 2 |
| Fase 4 | 30min | MÉDIO — validação quality |
| Fase 5 | 15min | BAIXO — integração automática |

**Total:** ~2h
