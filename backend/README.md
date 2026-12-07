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

## Lacunas conhecidas (fase 1)

- `activeAlerts` sempre 0, `hasActiveAlerts=true` devolve vazio e `reproductiveStatus` nulo: dependem dos módulos de
  alertas e reprodução. `openConflicts` (ficha do animal) e `counters.openSyncConflicts` (`/me`) já vêm do sync.
- Documento de empresa valida só a quantidade de dígitos (CNPJ 14, CPF 11), sem dígito verificador.
- `speciesId` de raças, cores e vacinas não é editável por PATCH (integridade).
- Animais criados por ADMIN ou VET contam como validados; N6 devolve 422 `already-validated` para eles.
- Genealogia: ascendentes precisam estar no escopo; nós fora dele voltam com `sex`, `birthDate` e `breedName` nulos.
  Mudar sexo ou nascimento de um ascendente não revalida os descendentes.
- K6 em `coat-colors` e `foods` devolve 400 (`NOT_SUPPORTED`).

## sync / privacy / export

Rotas: `POST /api/mobile/v1/sync/push` (Y2), `GET /api/mobile/v1/sync/pull` (Y3), `GET /api/web/v1/sync-conflicts`,
`GET /api/web/v1/sync-conflicts/{id}`, `POST /api/web/v1/sync-conflicts/{id}/resolve` (S1 a S3),
`GET /api/admin/v1/audit-log` (L1), `GET /api/admin/v1/tutors/{id}/personal-data` (P1),
`POST /api/admin/v1/tutors/{id}/anonymize` (P2), `GET /api/web/v1/me/personal-data` (P3),
`POST|GET /api/admin/v1/data-export-runs` e `GET /api/admin/v1/data-export-runs/{id}` (X1 a X3).
Changelogs: `110-sync.sql`, `121-audit-address-ix.sql`, `130-export.sql`.

Como funciona:
- Push: um lote, operações em ordem, uma transação por operação (`REQUIRES_NEW`). HTTP 200 sempre para lote legível;
  erro por operação vira `REJECTED` com o corpo Problem. Idempotência por `(userId, idempotencyKey)` e SHA-256 do pedido
  (chaves ordenadas): mesmo hash devolve `DUPLICATE` com a resposta guardada; hash diferente devolve `REJECTED`
  `idempotency-key-reuse` e não grava nada. Corpo máximo de 5 MB (413). ADMIN e OBSERVER recebem 403; TUTOR só envia
  `feeding_execution`, `animal` e `animal_identifier`. As entidades chegam por beans `SyncEntityHandler`; sem handler a
  operação é `REJECTED` (`validation-error`, `NOT_SUPPORTED`). Este módulo traz `animal`, `tutor`, `animal_identifier`
  e `coat_history`; os clínicos entram na integração.
- Conflitos: campo alterado no servidor depois do `baseVersion` mantém o valor do servidor e gera `sync_conflict`
  `FIELD` (a operação volta `CONFLICT`; os outros campos são aplicados). `UPSERT` de registro excluído gera
  `EDIT_AFTER_DELETE`. `DIVERGENT_CORRECTION` é criado pela porta `SyncConflictRecorder` e resolvido pelo bean
  `DivergentCorrectionResolver` da entidade. A resolução de campo é escrita normal (nova versão, `field_versions`,
  auditoria `CONFLICT_RESOLVE`); `CUSTOM` passa pela mesma validação do PATCH. Já resolvido: 409 `conflict-already-resolved`.
  ADMIN vê todos; VET vê os próprios dentro do escopo.
- Pull: junta as fontes `SyncPullSource` permitidas ao perfil por `server_seq`, corta em `limit` (padrão 500, máximo
  1000) sem separar linhas de mesmo `server_seq`, e só entrega linhas com `server_txid < pg_snapshot_xmin(pg_current_snapshot())`
  (ADR-012). OBSERVER recebe `animal.tutor` nulo e nunca `tutor`. Tombstones `DELETE` de saída de escopo (§9.3): vínculo de
  endereço ou de empresa removido, animal transferido para fora (lido do `audit_log`, `transferFromAddressId`) e tutor
  anonimizado.
- Anonimização (P2): `confirmation` = `ANONIMIZAR` e `reason` obrigatórios; zera nome, telefone e e-mail, desativa o
  usuário do tutor (revoga tokens), apaga valores do tutor em `sync_conflict` e `sync_operation.response`. Animais e
  registros clínicos ficam.
- Exportação (RF-B09, ADR-007): execução incremental por `server_seq` (de onde a última parou até a marca d'água
  segura), um arquivo por tabela em `petlives.export-dir/<AAAA>-W<SS>/<runId>/`. Pseudonimização por HMAC-SHA256 com
  `petlives.pseudonymization-salt` (ids de usuário e tutor); sem nome, telefone, e-mail, texto livre ou CEP/rua;
  coordenadas em 2 casas. Agendada (`petlives.export.cron`, padrão segunda 03:00) e manual. Uma por vez: 409
  `export-already-running`.

Desvios e lacunas (contrato silencioso, menor comportamento coerente):
- Exportação grava JSON Lines (`.jsonl`), não parquet (sem dependência nova); `files[].path` é relativo a `petlives.export-dir`.
- `sync_operation` sem `REVOKE UPDATE` (a anonimização precisa redigir a resposta). Rotina de expurgo por retenção não implementada.
- FKs `rejected_by_conflict_id` das tabelas clínicas ficam para a integração (faixa 140-149).
- O `deviceId` do corpo do push vai para `sync_operation.device_id`; o `device_id` da auditoria vem do cabeçalho `X-Device-Id`.
- Criar `animal_identifier` e `coat_history` pelo push exige `payload.animalId`; `animalId` foi acrescentado aos dados do
  pull dessas duas entidades. `DELETE` de identificador e de pelagem é rejeitado (imutáveis).
- P1 e P3: as listas clínicas (`measurements`, `vaccinations`, `reproductiveEvents`, `feedingExecutions`) são linhas cruas
  da tabela do módulo dono (chaves em camelCase) e vêm vazias enquanto a tabela não existir; os DTOs clínicos entram na integração.
- Tombstones: não há saída de escopo por troca de tutor para o perfil TUTOR; entrada em escopo (vínculo novo) exige reset
  do cursor no aparelho; cascata de `feeding_plan_version` e `feeding_plan_item` não implementada; um grupo grande de
  tombstones pode passar de `limit`. `lastSyncAt` do pull é ignorado.
- Auditoria: `action` limitada ao enum já existente (`CREATE`, `UPDATE`, `DELETE`, `CORRECT`, `STATE_CHANGE`, `LOGIN`,
  `LOGIN_FAILED`, `LOGOUT`, `PASSWORD_RESET`, `CONFLICT_RESOLVE`, `EXPORT`, `ANONYMIZE`, `VALIDATE`).
- Ganchos em outros módulos (mínimos): `UserMeFactory` (identity) e `AnimalService` (registry) leem a nova porta
  `shared/integration/OpenConflictQuery`, implementada pelo sync, para `counters.openSyncConflicts` e `openConflicts`.
