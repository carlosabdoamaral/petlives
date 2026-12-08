# PetLives

Monitoramento de saúde animal em campo: registro clínico, nutricional, reprodutivo e sanitário por veterinários, com histórico imutável, alertas por regras clínicas e relatórios. Dono: Carlos Amaral. Validação veterinária: Maria Eduarda (Duda), Unisul.

Fontes únicas:
- Requisitos: `docs/requisitos.md` (cópia da documentação oficial).
- Decisões técnicas (ADRs): `docs/decisoes.md`.
- Decisões veterinárias provisórias para as lacunas clínicas: `docs/decisoes-veterinarias.md`.
- Contratos de API e modelo de dados: `docs/contratos-api.md` e `docs/modelo-dados.md`.
- Design: `docs/design/telas/*.png` e `docs/design/html/*.dc.html` (estilos exatos).
- Andamento: `docs/progresso.md`.

## Stack (espelha a Intranet CIS)
- `frontend/`: portal web em Vue 3 + TypeScript + Vite, componentes em classes (vue-facing-decorator), estado em classes singleton reativas (sem Pinia), vue-router em history mode, Vitest. Referência de estilo de código: `C:\Users\carlos.a.amaral\Desenvolvimento\01_BITBUCKET\intranet-cis\frontend`.
- `backend/`: Kotlin + Spring Boot 4 (Java 21), Maven (wrapper `mvnw`), JUnit 5 + Testcontainers, PostgreSQL 16, Liquibase com changelogs em SQL (nunca XML/YAML), Spring Security com JWT (acesso 24 h, refresh 8 dias com rotação). Referência: `...\intranet-cis\backend`.
- App mobile Flutter: fase 2 (ver ADR-002). O backend já expõe `/api/mobile/v1` com sync.

## Camadas do frontend (dependência num único sentido)
data, types, utils (puros) → services → stores → views → components → layouts e App.vue
- services não importam stores nem views; stores nunca importam views ou components.
- components recebem dados por @Prop e emitem ações por $emit.
- Toda view é lazy. Título e descrição de cada página vêm de `src/data/paginas.ts`.
- Stores: classe singleton, chave de storage versionada (`petlives.<nome>.v1`), validação de cada campo lido.
- Textos em pt-BR, tokens em CSS variables (`src/styles/tokens.css`), mobile-first, breakpoint 900 px, foco visível, `prefers-reduced-motion`, contraste AA.
- Nunca só cor: severidade e estado sempre com ícone + texto + cor.

## Backend: monólito modular
Pacote raiz `com.carlosamaral.petlives`. Um subpacote por módulo (doc §9.3): `identity`, `organization`, `registry`, `clinical`, `health` (sanidade), `reproduction`, `nutrition`, `environment`, `alerts`, `sync`, `reports`, `dataexport`, `audit`, `privacy`, mais `shared` (infra comum). Dentro de cada módulo: `domain` (sem Spring), `application` (casos de uso), `adapter/web` e `adapter/persistence`.
- Código, tabelas e colunas em inglês (ADR-003). Mensagens ao usuário em pt-BR.
- Prefixos: `/api/mobile/v1`, `/api/web/v1`, `/api/admin/v1`. Erros em RFC 7807. Cabeçalho `X-Correlation-Id` propagado ao log.

## Regras de ouro (não negociáveis)
1. Escopo de dados = interseção empresa ∩ endereço do vínculo do usuário, aplicado no backend em TODA consulta e escrita. Admin é global. Esconder na interface não basta.
2. Observador nunca recebe dados pessoais de tutor (nome, telefone, e-mail): o backend omite, não o frontend.
3. Registros clínicos são append-only: correção gera nova versão com `previous_version_id` e motivo obrigatório. Nada clínico é apagado ou sobrescrito.
4. Todo registro clínico carrega autor, `event_at`, `recorded_at` e `source_device`.
5. Validação em dois níveis: limite rígido bloqueia (erro 422); faixa de referência só gera alerta, nunca bloqueia.
6. Regras de alerta e faixas de referência vivem no banco, versionadas, com `validated` (false até a Duda validar) e `source`. Nunca fixas no código.
7. Cadastros: last-write-wins por campo com detecção de conflito por versão de campo. Exclusão lógica (`deleted_at`).
8. Unidades SI no armazenamento (kg, °C, bpm, mpm, mmHg, cm, s).
9. Sem dados pessoais em logs, exportações para dados ou IA. Segredos só em `.env` (ignorado) e `.env.example`.
10. Migrações só Liquibase SQL. Nunca editar changelog já commitado: criar novo.
11. Nunca inventar endpoint, tabela ou campo fora dos contratos; se faltar, registrar em `docs/progresso.md` e avisar o orquestrador.
12. Testes e build passando antes de entregar. TDD no backend.

## Equipe de agentes (`.claude/agents/`)
- Orquestrador: sessão principal (Opus 5.5, esforço alto). Dono exclusivo dos arquivos compartilhados (pom.xml, `db.changelog-master.yaml`, router, `paginas.ts`, layout, App.vue, CLAUDE.md).
- Estrategistas (Opus 5.5, esforço médio/baixo): `estrategista-arquitetura`, `estrategista-produto-ux`, `revisor-seguranca-lgpd`.
- Especialista: `especialista-veterinario` (Opus 5.5, médio) decide lacunas clínicas de forma provisória e registra em `docs/decisoes-veterinarias.md`.
- Construtores (Sonnet 5.5): `dev-backend-kotlin`, `dev-frontend-vue`, `qa-testes`.
- Cada construtor é dono só da pasta do módulo e da faixa de changelog recebida no briefing.

## Comandos
Backend (`cd backend`): `docker compose up -d` (Postgres) · `./mvnw spring-boot:run` · `./mvnw test`
Frontend (`cd frontend`): `npm install` · `npm run dev` (porta 5173, proxy `/api` → :8080) · `npm test` · `npm run build`
Tudo junto: `docker compose up --build` na raiz.

## Git
GitFlow: trabalho em `develop` ou `feature/<modulo>-<tarefa>`; commits pequenos em português (feat/fix/docs/test/chore); nunca force-push nem reescrever `main`.
