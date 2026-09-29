# Spec Developed — Atlas ECM

Registro cronológico de funcionalidades concluídas (ver `.agents/rules/sdd-workflow-standard.md` §3).

- 2026-09-09 — tenant-user-management — Completed — harness_final 4/4 — D2/P1-A/B fixes — archive `.spec/archive/20260909-tenant-user-management/` (SPEC/PLAN/TASKS + harness/*.png) — Delta Specs: sem alvo `.doc/` (merge NÃO; alvos AGENTS.md + `.agents/rules/*` fora do escopo desta tarefa).
- 2026-09-10 — document-management — Completed — governança final sem src: tech-debts `.spec/tech-debts/document-management/TASKS.md` (P1×4/P2×5/P3×3) — P1 quota/Swagger-prod#12/CleanupJob-físico/backup-FS; P2 S3-adapter/OCR/Solr/preview-PDF/Accept-Ranges; P3 debounce/z-index/✕→lucide.
- 2026-09-11 — folder-management — Completed (11/13) — archive `.spec/archive/20260911-folder-management/` (SPEC/PROPOSAL/PLAN/TASKS + harness/REPORT.md + 11 png; sem VERIFY — 2 FAIL B-NEW-001) — fixados B-003/B-004; débito aberto B-NEW-001 P1 (root guard create+update) + B-005 P2 (types 500); bugs mantidos `.spec/bugs/folder-harness/` + `.spec/bugs/document-harness/`.
- 2026-09-11 — drive — Completed — adoção `/drive` oficial (preterido `drive-style-navigation`) — harness `.spec/frontend/drive-prototype/harness/` (drive-*.png 9 + official-*.png 6) — decisões: root guard (raiz sem docs), select membros.
- 2026-09-16 — ecm-mvp-beta (Discovery) — Fase 0 concluída — 4 agentes + 14 decisões pendentes — docs: .doc/especificacao-requisitos-ecm.md + .doc/roadmap-mvp-beta.md + delta .doc/arquitetura-backend.md — épicos E1..E10 registrados em workflow-state.json — aguardando portão P0→P1.
