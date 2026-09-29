# TASKS: SDD Orchestrator Enhancement

## Fase 1: sdd-feedback Skill

### T1.1: Criar SKILL.md principal
- [ ] Template 10-point summary
- [ ] Mapeamento comando → artefato
- [ ] Integração com Brain (auto-store)
- **Arquivo:** `.agents/skills/sdd-feedback/SKILL.md`

### T1.2: Criar summary template
- [ ] Formato markdown padronizado
- [ ] Placeholders para cada seção
- [ ] Exemplo preenchido
- **Arquivo:** `.agents/skills/sdd-feedback/references/summary-template.md`

## Fase 2: feature-status-dashboard Skill

### T2.1: Criar SKILL.md principal
- [ ] Parser de workflow-state.json
- [ ] Cálculo de progresso (20/40/60/80/100)
- [ ] Renderização brief vs detailed
- **Arquivo:** `.agents/skills/feature-status-dashboard/SKILL.md`

### T2.2: Criar status template
- [ ] Formato brief (1 linha)
- [ ] Formato detailed (full tree)
- [ ] Dependency visualization
- **Arquivo:** `.agents/skills/feature-status-dashboard/references/status-template.md`

## Fase 3: workflow-state.json Schema

### T3.1: Expandir schema
- [ ] Adicionar array `features`
- [ ] Adicionar `feature_management`
- [ ] Manter compatibilidade retroativa
- **Arquivo:** `workflow-state.json`

## Fase 4: Traceability Asserts

### T4.1: Criar traceability gate
- [ ] Critérios de aprovação (score ≥80%)
- [ ] Checklist de validação
- **Arquivo:** `.agents/skills/sdd-compiler/asserts/traceability-gate.md`

### T4.2: Criar trace template
- [ ] Formato de relatório
- [ ] Mapeamento spec→code→task
- **Arquivo:** `.agents/skills/sdd-compiler/references/trace-template.md`

## Fase 5: Brain Integration

### T5.1: Atualizar workflow-rules.md
- [ ] Seção SDD com novos comandos
- [ ] Triggers naturais documentados
- **Arquivo:** `.agents/rules/workflow-rules.md`

### T5.2: Configurar brain_store automático
- [ ] After summary: lição se gap encontrado
- [ ] After archive: resumo da feature
- **Integração:** `.agents/skills/sdd-feedback/SKILL.md`
