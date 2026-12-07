# Decisões técnicas (ADRs)

Cada decisão tem contexto, decisão e consequência. Decisões clínicas ficam em `decisoes-veterinarias.md`.

## ADR-001 · Portal web em Vue 3 em vez de Angular (2026-12-06)
- Contexto: a documentação (§9.2) previa Angular. O dono pediu Vue, seguindo a stack da Intranet CIS.
- Decisão: Vue 3 + TypeScript + Vite, componentes em classes (vue-facing-decorator), stores singleton sem Pinia, Vitest.
- Consequência: mesma base de conhecimento da Intranet CIS; a seção 9.2 da documentação passa a valer com Vue no lugar de Angular.

## ADR-002 · App mobile Flutter fica para a fase 2 (2026-12-06)
- Contexto: escopo desta entrega definido pelo dono como backend + portal Vue.
- Decisão: o backend já implementa `/api/mobile/v1` (login, catálogos, sync push/pull idempotente por cursor) para o app consumir depois. O portal também permite registrar atendimento (padrões das telas 1B/1C) para o piloto funcionar sem o app.
- Consequência: o funcionamento offline total (SQLite, outbox no aparelho) só chega com o Flutter.

## ADR-003 · Idioma do código em inglês, interface em português (2026-12-06)
- Contexto: §9.3 manda código em inglês; a Intranet CIS usa nomes em português.
- Decisão: código, tabelas e colunas em inglês (ex.: `reference_range`, `server_seq`, `event_at`). Interface, mensagens de erro ao usuário e documentação em pt-BR.
- Consequência: mapeamento do glossário em `docs/modelo-dados.md`.

## ADR-004 · Aferição em tabela única com JSONB (2026-12-06)
- Decisão: tabela `measurement` com `type`, `numeric_value`, `unit`, `method`, `details JSONB`, `previous_version_id`, `correction_reason`. Segue o modelo aprovado no §9.6.

## ADR-005 · Identificadores UUID v7 gerados no cliente (2026-12-06)
- Decisão: o backend aceita o UUID enviado pelo cliente (validando formato) e gera UUID v7 quando ausente. `server_seq` (sequência global `BIGSERIAL`) é o cursor do pull.

## ADR-006 · Autenticação própria com JWT (2026-12-06)
- Decisão: Spring Security, senha com BCrypt, token de acesso de 24 h, refresh de 8 dias com rotação e revogação em tabela, bloqueio após 5 tentativas falhas por 15 min. Recuperação de senha por e-mail via SMTP (Gmail) configurável por variável de ambiente.

## ADR-007 · Observabilidade e infraestrutura nesta entrega (2026-12-06)
- Decisão: docker compose local (Postgres, backend, frontend), GitHub Actions com build e testes, Actuator health, logs JSON com correlação. ELK, SonarQube, Traefik, Azure, Databricks e IA ficam como itens seguintes; a exportação incremental pseudonimizada (RF-B09) é entregue como job que gera arquivos.
