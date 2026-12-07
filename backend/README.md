# PetLives backend

Kotlin + Spring Boot 4 (Java 21), PostgreSQL 16, Liquibase (changelogs em SQL), Spring Security com JWT.
Monólito modular em `com.carlosamaral.petlives`: `shared`, `identity`, `organization`, `registry`, `catalog`
(os demais módulos entram nas próximas fases). Dentro de cada módulo: `domain` (sem Spring), `application`,
`adapter/web`, `adapter/persistence`.

## Como rodar

1. Copie `.env.example` para `.env` e preencha. `JWT_SECRET` precisa de pelo menos 32 bytes em base64
   (`openssl rand -base64 48`); `DB_PASSWORD` e `PSEUDONYMIZATION_SALT` são aleatórios. O `.env` é ignorado pelo git.
2. Suba o Postgres: `docker compose up -d`. Se a porta 5432 estiver ocupada, defina `DB_PORT` e ajuste `DB_URL` no `.env`.
   Se outro projeto seu usa uma pasta chamada `backend`, passe `-p petlives` para o compose não confundir os projetos.
3. Carregue o `.env` no shell, porque `spring-boot:run` não lê o arquivo:
   `set -a; . ./.env; set +a; ./mvnw spring-boot:run` (porta 8080; troque com `SERVER_PORT`).
4. Com `LIQUIBASE_CONTEXTS=default,dev`, a migração 905 cria o administrador de desenvolvimento
   `admin@petlives.local` com a senha `petlives-dev`. Nunca use o contexto `dev` em produção.

Prefixos: `/api/web/v1`, `/api/mobile/v1`, `/api/admin/v1`. Erros em RFC 7807 (`application/problem+json`).
O cabeçalho `X-Correlation-Id` é aceito, gerado quando falta, devolvido e propagado ao log (JSON).

## Testes

`./mvnw test`. Precisa de Docker (Testcontainers sobe um Postgres 16).

Base de integração: estenda `AbstractIntegrationTest` (`src/test/kotlin/.../support`).
- Todas as classes compartilham um único contexto Spring e um único Postgres (`PostgresTestConfig`, `@ServiceConnection`).
  Por isso: sem propriedades por classe, sem `@DirtiesContext`, sem `@MockitoBean`.
- Sem truncar tabelas. Cada teste cria dados únicos com o `fx` (`TestFixtures`): `fx.admin()`, `fx.vet(companies, addresses)`,
  `fx.observer(...)`, `fx.tutorUser(...)`, `fx.company()`, `fx.address()`, `fx.tutor()`, `fx.animal()`.
- Chamadas: `get`, `post`, `patch`, `put`, `delete` (usuário de teste já traz o token). Resposta `Resp`:
  `expect(status)`, `expectProblem(status, slug)`, `errorCodes()`, `get(campo)`.
- E-mails saem por `CapturingEmailGateway` (`mail.lastTo`, `mail.lastTokenTo`).
- Nomes de teste com crases não podem conter `:`.

## Catálogo clínico (seed)

A migração 900 é gerada por `scripts/gerar_seed_catalogo.py` a partir de `docs/semente-clinica.json`:
`PYTHONUTF8=1 python backend/scripts/gerar_seed_catalogo.py`. Regras de alerta e faixas entram com `validated=false`
até a validação veterinária. Não existe seed de cores de pelagem.

## Regras que o código garante

Escopo = empresa ∩ endereço do vínculo, em toda consulta e escrita (`ScopeService`). Observador nunca recebe dados
pessoais de tutor (o backend omite). Cadastros usam last-write-wins por campo com `baseVersion` (409 `field-conflict`).
Catálogos usam `baseVersion` como trava otimista (409 `version-conflict`). Exclusão lógica (`deleted_at`).
Auditoria mascara campos pessoais como `{"changed": true}`.

## clinical/alerts

Módulos `clinical` (E1–E6, R1, R2; changelog 050) e `alerts` (L2–L6; changelog 100). Regras de alerta, faixas, limites
rígidos e modelos de anamnese são lidos do banco a cada avaliação; nada clínico é fixo no código.

- **Versão vigente** de uma aferição ou anamnese = nenhuma outra linha a aponta em `previous_version_id` e
  `rejected_by_conflict_id` é nulo. Corrigir uma versão que já tem correção grava a nova versão, marca as concorrentes
  `divergent_correction=true` e chama `SyncConflictRecorder` (via `ObjectProvider`; sem sync, só marca). Corrigir versão
  preterida: 422 `version-rejected`. `DivergentCorrectionResolver` existe para `measurement` e `anamnesis`.
- **Perfis**: criar atendimento, aferição e anamnese e finalizar é só VET (ADMIN recebe 403 `admin-cannot-record-clinical`,
  OBSERVER e TUTOR 403 `forbidden`); corrigir é VET ou ADMIN (ADR-016). TUTOR só lê atendimentos do próprio animal e
  nunca recebe `alerts` nem `references`. OBSERVER lê tudo do escopo, sem dado de tutor.
- **Alertas**: `AlertEvaluationPort` implementa RANGE (limiar, comparação com referência, faixas etárias, vias de
  temperatura, raça braquicefálica, prioridade e rebaixamento), substituição por maior severidade por grandeza (ADR-018),
  PA com `useMean`/`discardFirst`, ECC por `scaleCode`, COMPOSITE (atendimento e ambiente: AMB-IDX-01, AMB-CRIT-01),
  CATEGORICAL, TREND (perda de peso, só mesmo método) e SCHEDULE. Corrigir uma aferição resolve os alertas RANGE da versão
  anterior (`resolved_by` nulo, nota "Aferição corrigida"). `dedup_key` conforme §3.10 com índice parcial único
  (OPEN/ACKNOWLEDGED).
- **Job SCHEDULE**: `AlertScheduleJob` (`petlives.alerts.schedule-cron`, padrão a cada 15 min) chama
  `AlertScheduleService.runScheduleEvaluation(asOf)`, que reúne os beans `ScheduleCandidateSource` (health, reproduction e
  nutrition ainda não os fornecem: sem fonte, o job não faz nada). Horizonte `petlives.alerts.schedule-horizon-days` (60).
  `ScheduleSubjectChanged` reavalia um sujeito: o que a fonte deixa de listar ou lista como atendido é resolvido pelo
  sistema com a nota "Prazo atendido".
- **Registry (item 3)**: `AnimalSummary.activeAlerts` e o filtro `hasActiveAlerts` agora leem a tabela `alert`
  (TUTOR sempre zero e `hasActiveAlerts=true` vazio para ele).

### Decisões nas lacunas do contrato

- Sem FK em `rejected_by_conflict_id` (a tabela `sync_conflict` é criada em 110); o FK pertence à faixa 140–149.
- Criação por push (`SyncEntityHandler`) de `measurement` e `anamnesis` exige `payload.encounterId` (o payload do
  contrato não traz o atendimento). Correção usa `payload.previousVersionId`. DELETE devolve `immutable-record`.
  `encounter` com `status=FINISHED` finaliza.
- Datas e horas dos corpos são truncadas a microssegundos (precisão do PostgreSQL) antes de comparar conteúdo.
- `method` só é obrigatório em TEMPERATURE e WEIGHT. Temperatura por via sem faixa comparável (ex.: auricular) vira
  `referenceStatus=NOT_COMPARABLE`.
- Percentual sugerido na hidratação = `min_percent` da faixa HYD que casa com os sinais; o déficit usa o último peso até
  o `eventAt`.
- Listas (E1) e pull de `encounter` devolvem o `EncounterDto` enxuto (`measurements`, `alerts` e `references` vazios,
  `anamnesis` nulo); o detalhe (E3) traz tudo. `address` nos DTOs de atendimento e alerta é o endereço atual do animal.
- Atendimento já aberto do mesmo veterinário: 409 `encounter-already-open` com `existingEncounterId`. Mesmo `id` e
  mesmo conteúdo em E2/E4/E5 devolve 200 com o existente; outro conteúdo, 409 `id-already-used`.
- `excludeDaysAfterParturition` (TREND) só vale quando a tabela `reproductive_event` existe; hoje é ignorado.
- Alerta SCHEDULE descartado, ou resolvido por pessoa, não é recriado para o mesmo `dedup_key` (o contrato de ADR-014
  fala em "novo alerta" só após resolução automática).
- Auditoria: criação de alerta não gera linha (só as mudanças de estado, `STATE_CHANGE`, sem texto livre; a nota fica em
  `alert.resolution_note` ou `alert.dismiss_note`). Resolução do sistema grava `STATE_CHANGE` com `source_device=SYSTEM`.
- Pull de entidades clínicas não emite tombstones de saída de escopo (registros clínicos nunca são apagados).
- Candidatos falsos de teste ficam em `src/test/.../alerts/FakeScheduleSources.kt` (inertes quando vazios).

## Lacunas conhecidas (fase 1)

- `reproductiveStatus` nulo, `openConflicts` vazio, `openSyncConflicts` 0: dependem dos módulos de reprodução e sync.
- Documento de empresa valida só a quantidade de dígitos (CNPJ 14, CPF 11), sem dígito verificador.
- `speciesId` de raças, cores e vacinas não é editável por PATCH (integridade).
- Animais criados por ADMIN ou VET contam como validados; N6 devolve 422 `already-validated` para eles.
- Genealogia: ascendentes precisam estar no escopo; nós fora dele voltam com `sex`, `birthDate` e `breedName` nulos.
  Mudar sexo ou nascimento de um ascendente não revalida os descendentes.
- K6 em `coat-colors` e `foods` devolve 400 (`NOT_SUPPORTED`).
