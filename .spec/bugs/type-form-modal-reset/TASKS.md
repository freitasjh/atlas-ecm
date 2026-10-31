# Bug — `TypeFormModal.vue` não reseta o formulário (informações de outro tipo persistem)

> Origem: H3 E2E Greenfield do ciclo `metadata-rich-fields` (C-03), passo 5 (criar tipo documental), 2026-10-31.
> Classificação: **P1** (quebra UX — criação de tipo documental não funciona em sequência).
> Dono: orquestrador → delegado ao `developer-engineer` (frontend).

## Sintoma

Ao criar um tipo documental e, em seguida, tentar criar outro (ou editar), o formulário do `TypeFormModal.vue`
**não é resetado**: os campos do tipo anterior persistem e a criação do novo tipo falha ou grava
dados do tipo anterior. Erro de console:

```
TypeError: Cannot read properties of undefined (reading 'fields')
    at resetForm (TypeFormModal.vue:42:59)
    at watch.immediate (TypeFormModal.vue:54:11)
```

E, de forma secundária:

```
TypeError: Cannot read properties of null (reading 'emitsOptions')
    at shouldUpdateComponent (chunk-B665PHYY.js:7081:27)
```

## Evidência (H3)

- URL no momento: `/types` (Tipos documentais).
- Console: 3 erros (1 probe pré-auth 401 esperado + 2 erros de app acima).
- Network: 100 requests, sem 5xx.
- Passo 5 (criar tipo documental) foi o último executado antes da falha.

## Hipótese de causa raiz (a confirmar pelo developer)

`resetForm` em `TypeFormModal.vue:42` acessa `.fields` de um objeto que é `undefined` naquele momento —
provavelmente porque o `watch.immediate` dispara antes de `props.type`/`form` estarem populados, ou
porque o reset é chamado com `null`/`undefined` em vez de `{ fields: [] }`. O segundo erro
(`emitsOptions` em null) sugere que o componente filho que recebe os campos está sendo desmontado
durante o reset.

## Correção esperada

1. Tornar `resetForm` defensivo: `form.fields ??= []` (ou guard `if (!form) return`).
2. Garantir que o watcher só dispara após o formulário estar inicializado.
3. Adicionar teste unitário (`TypeFormModal.spec.ts`) cobrindo: abrir modal vazio (sem tipo) e
   verificar que `fields` é `[]` e não lança; abrir com tipo existente e verificar reset ao fechar.
4. Verificar que a criação de um segundo tipo não herda os campos do primeiro.

## Regras

- Bugfix (workflow de bugfix, Fase B1..B4) — não é SDD completo.
- Teste unitário obrigatório (`*.spec.ts`).
- Chrome DevTools obrigatório na B3 (Network + Console zero erros).
- `brain_store` ao fechar (scope `projetos`).

## Pendência

- Criado durante H3, passo 5. H3 interrompido em 5/12.
- O próximo passo (passo 6, upload de documento) **depende** de um tipo documental válido — que
  hoje não pode ser criado em sequência. Este bug bloqueia a continuação do H3.
EOF
echo 'bug registrado'