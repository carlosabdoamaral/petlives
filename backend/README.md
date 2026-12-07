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

- `activeAlerts` sempre 0, `hasActiveAlerts=true` devolve vazio, `reproductiveStatus` nulo nos machos e quando o módulo reproduction está ausente, `openConflicts` vazio,
  `openSyncConflicts` 0: dependem dos módulos de alertas, reprodução e sync.
- Documento de empresa valida só a quantidade de dígitos (CNPJ 14, CPF 11), sem dígito verificador.
- `speciesId` de raças, cores e vacinas não é editável por PATCH (integridade).
- Animais criados por ADMIN ou VET contam como validados; N6 devolve 422 `already-validated` para eles.
- Genealogia: ascendentes precisam estar no escopo; nós fora dele voltam com `sex`, `birthDate` e `breedName` nulos.
  Mudar sexo ou nascimento de um ascendente não revalida os descendentes.
- K6 em `coat-colors` e `foods` devolve 400 (`NOT_SUPPORTED`).

## health, reproduction, nutrition, environment

Rotas: V1–V4 e R3 (vacinação), Q1–Q3 e R4 (reprodução), F1–F8 e R5 (plano alimentar), M1–M3 e R6 (avaliação ambiental),
todas em `/api/web/v1`. Changelogs `060-health.sql`, `070-reproduction.sql`, `080-nutrition.sql`, `090-environment.sql`.
Regras comuns em `shared/clinicalcommon` (nenhum módulo importa classes de outro): VET cria, ADMIN recebe 403
`admin-cannot-record-clinical`, VET e ADMIN corrigem (ADR-016), `event-in-future` (tolerância de 5 min), correção só por nova
versão com motivo, correção concorrente da mesma versão vira `divergent_correction` e chama `SyncConflictRecorder`
(via `ObjectProvider`; sem o módulo sync nada é registrado), `version-rejected` para versão preterida. O mesmo caminho de
escrita atende a web e o push do sync (`WriteCtx`): `id` repetido com conteúdo diferente dá 409 `id-already-used` na web
e 422 `immutable-record` no sync.

Portas implementadas: `ScheduleCandidateSource` (VACCINE_NEXT_DOSE_DUE, EXPECTED_PARTURITION, FEEDING_OCCURRENCE),
`SyncEntityHandler` (vaccination, reproductive_event, feeding_plan, feeding_execution, environment_assessment),
`SyncPullSource` (essas mais feeding_plan_version, feeding_plan_item), `DivergentCorrectionResolver` (vaccination,
reproductive_event, feeding_execution, environment_assessment). `AlertEvaluationPort` e `SyncConflictRecorder` são
consumidas por `ObjectProvider`: ausentes, `EnvironmentAssessmentDto.alerts` vem vazio e nenhum conflito é gravado.
`ReproductiveStatusPort` (novo, em `shared/integration`) deixa a ficha do animal (registry) mostrar o estado reprodutivo.

Decisões e lacunas (o contrato não fecha estes pontos; adotado o menor comportamento coerente):
- Esta base não tem as migrações `050` (clinical) nem `110` (sync). A função `guard_append_only_record()` é criada em
  `060-health.sql`; `encounter_id` e `rejected_by_conflict_id` ficam sem FK. A FK de `encounter_id` é criada
  condicionalmente (`to_regclass('encounter')`); a de `sync_conflict` deve ser acrescentada quando o módulo existir.
  O teste de `version-rejected` é pulado enquanto `sync_conflict` existir (preterir exige conflito real).
- Próxima dose (`modelo-dados` §3.6): a data por idade da próxima dose da série nunca fica antes da aplicação.
  `withdrawalEndsAt` usa a data local da aplicação. A antecedência da agenda vem de `species.vaccine_alert_lead_days`
  (sem valor, `defaultDaysBefore` da regra VAC-AGENDA-01 no banco). `nextDoseDueDate` informado e diferente do cálculo marca `nextDoseAdjusted`.
  Em correção feita por ADMIN o veterinário responsável da versão original é mantido.
- Reprodução: `HEAT` também exige fêmea (`invalid-sex-for-event`); `WEANING` vale para qualquer sexo. Reprodutor
  (`sireAnimalId`) precisa ser macho da mesma espécie e estar no escopo de quem grava; senão 422 `invalid-links`.
  Campos de diagnóstico só no tipo `PREGNANCY_DIAGNOSIS`; dados de parto e `offspring` só em `BIRTH`; `offspring` não é aceito em correção (R4).
  As crias herdam espécie, endereço, mãe, pai (ou externo) e o tutor da mãe, com `birth_date` = data local do parto, raça
  `UNDEFINED` e `birth_event_id`; repetir o mesmo `id` do parto não duplica as crias. `gestation_reference`: raça, senão espécie.
  Parto sem `postpartum_days` na referência: `POSTPARTUM` só no dia do parto, depois `LACTATING` (sem `WEANING`).
  Diagnóstico positivo sem idade gestacional herda a data prevista da cobertura/IA anterior.
- Plano alimentar: F1 encerra (status `ENDED`) o plano ativo cuja versão vigente já terminou; o status `ENDED` do DTO é
  calculado (versão vigente com `effectiveValidTo` no passado). F2 (lista de planos) e F5 (ocorrências) devolvem arrays,
  pois o contrato não os define como `Page`; F5 aceita no máximo 31 dias, F7 90 dias e F8 7 dias. F7 sem `animalId` traz
  `byAnimal`. Em F8 o cursor é em memória (`scheduledAt`, `planItemId`). ADMIN marca e corrige execuções (ADR-016); TUTOR só
  as dos próprios animais e só corrige as que ele mesmo marcou.
- Sync de `feeding_plan`: o payload é o `FeedingPlanCreateRequest` ou `{ "newVersion": FeedingPlanVersionInput }`.
  Marcação do mesmo horário por dois aparelhos com conteúdo diferente entra como correção divergente da original
  (nenhuma é perdida; ambas ficam `divergent_correction`); com o mesmo conteúdo é duplicata.
- Avaliação ambiental: pontos e faixas do índice vêm de `clinical_setting`; alertas AMB-* vêm do `AlertEvaluationPort`.
