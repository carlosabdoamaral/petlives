# PetLives backend

Kotlin + Spring Boot 4 (Java 21), PostgreSQL 16, Liquibase (changelogs em SQL), Spring Security com JWT.
Monólito modular em `com.carlosamaral.petlives`: `shared`, `identity`, `organization`, `registry`, `catalog`
(os demais módulos entram nas próximas fases). Dentro de cada módulo: `domain` (sem Spring), `application`,
`adapter/web`, `adapter/persistence`.

## Como rodar

1. Copie `.env.example` para `.env` e preencha. `JWT_SECRET` precisa de pelo menos 32 bytes em base64
   (`openssl rand -base64 48`); `PSEUDONYMIZATION_SALT` precisa de pelo menos 32 caracteres (`openssl rand -hex 32`); `DB_PASSWORD` é aleatório. O `.env` é ignorado pelo git.
2. Suba o Postgres: `docker compose up -d`. Se a porta 5432 estiver ocupada, defina `DB_PORT` e ajuste `DB_URL` no `.env`.
   Se outro projeto seu usa uma pasta chamada `backend`, passe `-p petlives` para o compose não confundir os projetos.
3. Carregue o `.env` no shell, porque `spring-boot:run` não lê o arquivo:
   `set -a; . ./.env; set +a; ./mvnw spring-boot:run` (porta 8080; troque com `SERVER_PORT`).
4. O `.env.example` vem com `LIQUIBASE_CONTEXTS=default`. Para desenvolvimento local troque por `default,dev`: a migração 905
   cria o administrador `admin@petlives.local` com a senha `petlives-dev`. Nunca use o contexto `dev` em homologação ou
   produção: a API recusa subir com `dev` quando `APP_URL` não é `localhost`/`127.0.0.1` (`DevContextGuard`).
5. No mesmo contexto, a migração 910 (`910-seed-demo.sql`) carrega a demonstração do doc §6.1: 2 empresas, 3 endereços,
   10 animais com histórico clínico, vacinas, reprodução, plano alimentar, alertas e 3 conflitos de sincronização.
   As datas são relativas a `now()` (fuso America/Sao_Paulo), então a semente é "de hoje" a cada instalação nova.
   Usuários demo, todos com a senha `petlives-dev`: `helena.bortolini@petlives.local` e `marcos.lemos@petlives.local`
   (veterinários), `aluno@petlives.local` (observador) e `rafael.menegazzo.tutor@petlives.local` (tutor).
   Para rever a demonstração, apague o banco (`docker compose down -v`) e suba de novo. O `DemoSeedIntegrationTest`
   roda a semente em um Postgres próprio, sem afetar o contexto compartilhado dos testes.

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
  CATEGORICAL, TREND (perda de peso, só mesmo método) e SCHEDULE. Corrigir uma aferição resolve os alertas RANGE e TREND da versão
  anterior e os COMPOSITE do atendimento que usaram as grandezas dela (`resolved_by` nulo, nota "Aferição corrigida"), e
  reavalia (R-05). `dedup_key` conforme §3.10 com índice parcial único
  (OPEN/ACKNOWLEDGED).
- **Job SCHEDULE**: `AlertScheduleJob` (`petlives.alerts.schedule-cron`, padrão a cada 15 min) chama
  `AlertScheduleService.runScheduleEvaluation(asOf)`, que reúne os beans `ScheduleCandidateSource` (health, reproduction e
  nutrition ainda não os fornecem: sem fonte, o job não faz nada). Horizonte `petlives.alerts.schedule-horizon-days` (60).
  `ScheduleSubjectChanged` reavalia um sujeito: o que a fonte deixa de listar ou lista como atendido é resolvido pelo
  sistema com a nota "Prazo atendido".
- **Registry (item 3)**: `AnimalSummary.activeAlerts` e o filtro `hasActiveAlerts` agora leem a tabela `alert`
  (TUTOR sempre zero e `hasActiveAlerts=true` vazio para ele).

### Revisão veterinária (changelogs 041 e 901)

`041-gestation-lactation.sql` cria `gestation_reference.lactation_max_days` (somente leitura nos DTOs; vai no pacote K1 como
`lactationMaxDays`). `901-seed-catalog-rev.sql` NÃO edita a 900: cada item aposenta a linha vigente (`active=false`,
`retired_at=now()`) e insere `rule_version + 1` com `validated=false` e fonte citando o REV:
limites rígidos de peso com divisores `{10,100,1000}` (REV-04); `excludeDaysAfterParturition` nas regras de perda de peso
(REV-06); rebaixamento de FC-EQU-02 em `POST_EXERCISE` (REV-12); `supersedes` de COLICA-EQU-01 sobre FC-EQU-02 (REV-11) e das
regras VAC-AGENDA/PLANO-EXEC (sem dedup duplicado); `ageGroups`/`recommendedReadings` nas regras de pressão (REV-13);
referências de gestação v2 com `postpartum_days` e `lactation_max_days` (REV-07); `clinical_setting`
`LACTATION_REQUIRES_OFFSPRING`. A regra de supersessão é do motor: `AlertEngine` (RANGE/COMPOSITE) e `AlertScheduleService`
(SCHEDULE, em duas passadas, sem criar e resolver o mesmo alerta a cada rodada) resolvem os alertas das regras listadas em
`supersedes` com a nota "Substituído por <código>". O alerta de TPC vem só da aferição CRT; o `crtSeconds` da hidratação só
alimenta a composta COLICA-EQU-01 (REV-18). Texto dos alertas (T-01, T-05, T-07, R-15): terminologia dos ruídos, rótulos do
checklist ambiental lidos do catálogo, ECC com a escala ("3/9") e datas absolutas nos alertas de agenda ("prevista para
dd/MM/aaaa"), nunca "em N dias".

Outras regras: sugestão de limite rígido de peso só com peso anterior (±30 %, REV-04); próxima dose por idade com mínimo de
14 dias (REV-08); vacina inativa aceita sem agenda, mesmo com data informada à mão (REV-09; o aviso "vacina inativa no catálogo" também espera um campo de avisos na resposta); `milkWithdrawalEndsAt`/`meatWithdrawalEndsAt` (REV-16); estado
reprodutivo com limite de lactação e crias vivas (REV-07, lido da referência ativa); aderência com PARCIAL = 0,5 e atraso só
após 60 min (REV-14); o peso fora da faixa da raça não conta em "fora da faixa" nos relatórios (REV-15). Pendências de contrato:
lote vencido continua 422 `lot-expired` (REV-09 pede aceitar com aviso e observação obrigatória: falta o campo de observação
na vacinação e um campo de avisos na resposta); a nota "lactação presumida encerrada" (REV-07) não tem campo no
`ReproductiveStatus`; R-21 aguarda decisão da Duda.

### Decisões nas lacunas do contrato

- Sem FK em `rejected_by_conflict_id` (a tabela `sync_conflict` é criada em 110); o FK pertence à faixa 140–149.
- Criação por push (`SyncEntityHandler`) de `measurement` e `anamnesis` exige `payload.encounterId` (o payload do
  contrato não traz o atendimento). Correção usa `payload.previousVersionId`. DELETE devolve `immutable-record`.
  `encounter` com `status=FINISHED` finaliza.
- Datas e horas dos corpos são truncadas a microssegundos (precisão do PostgreSQL) antes de comparar conteúdo.
- `method` só é obrigatório em TEMPERATURE e WEIGHT. Temperatura por via sem faixa comparável (ex.: auricular) vira
  `referenceStatus=NOT_COMPARABLE`.
- Hidratação (REV-02/03): sinais opcionais ("não avaliado"); sinal não avaliado nunca casa faixa; faixas com TPC só valem
  com `crtSeconds` medido; `suggestedPercent` = 0 na faixa < 5 %, ponto médio nas faixas com máximo e o mínimo nas abertas;
  `deficitMl` só quando o percentual é maior que 0. O déficit usa o último peso até o `eventAt`.
- Listas (E1) e pull de `encounter` devolvem o `EncounterDto` enxuto (`measurements`, `alerts` e `references` vazios,
  `anamnesis` nulo); o detalhe (E3) traz tudo. `address` nos DTOs de atendimento e alerta é o endereço atual do animal.
- Atendimento já aberto do mesmo veterinário: 409 `encounter-already-open` com `existingEncounterId`. Mesmo `id` e
  mesmo conteúdo em E2/E4/E5 devolve 200 com o existente; outro conteúdo, 409 `id-already-used`.
- `excludeDaysAfterParturition` (TREND) conta do último `BIRTH` ou `ABORTION` vigente; a pesagem anterior ao evento nunca
  é base para uma pesagem posterior a ele (REV-06). Os valores (30 dias cães/gatos, 14 equinos) vêm da `901`.
- Alerta SCHEDULE descartado, ou resolvido por pessoa, não é recriado para o mesmo `dedup_key` (o contrato de ADR-014
  fala em "novo alerta" só após resolução automática).
- Auditoria: criação de alerta não gera linha (só as mudanças de estado, `STATE_CHANGE`, sem texto livre; a nota fica em
  `alert.resolution_note` ou `alert.dismiss_note`). Resolução do sistema grava `STATE_CHANGE` com `source_device=SYSTEM`.
- Pull de entidades clínicas não emite tombstones de saída de escopo (registros clínicos nunca são apagados).
- Candidatos falsos de teste ficam em `src/test/.../alerts/FakeScheduleSources.kt` (inertes quando vazios).

## Lacunas conhecidas (fase 1)

- `activeAlerts` e `hasActiveAlerts` vêm do módulo de alertas; `reproductiveStatus` do módulo reproduction (nulo nos machos);
  `openConflicts` (ficha do animal) e `counters.openSyncConflicts` (`/me`) do sync.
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
  e `coat_history`; os clínicos entram por handlers dos módulos clinical, health, reproduction, nutrition e environment.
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
- FKs `rejected_by_conflict_id` das tabelas clínicas e FKs de `alert` (vacinação, evento reprodutivo, item de plano e avaliação) estão em `140-integration.sql`.
- O `deviceId` do corpo do push vai para `sync_operation.device_id`; o `device_id` da auditoria vem do cabeçalho `X-Device-Id`.
- Criar `animal_identifier` e `coat_history` pelo push exige `payload.animalId`; `animalId` foi acrescentado aos dados do
  pull dessas duas entidades. `DELETE` de identificador e de pelagem é rejeitado (imutáveis).
- P1 e P3: as listas clínicas (`measurements`, `vaccinations`, `reproductiveEvents`, `feedingExecutions`) trazem todas as versões
  como os DTOs dos módulos donos (os mesmos das listas web), não mais linhas cruas.
- Tombstones: não há saída de escopo por troca de tutor para o perfil TUTOR; entrada em escopo (vínculo novo) exige reset
  do cursor no aparelho; cascata de `feeding_plan_version` e `feeding_plan_item` não implementada; um grupo grande de
  tombstones pode passar de `limit`. `lastSyncAt` do pull é ignorado.
- Auditoria: `action` limitada ao enum já existente (`CREATE`, `UPDATE`, `DELETE`, `CORRECT`, `STATE_CHANGE`, `LOGIN`,
  `LOGIN_FAILED`, `LOGOUT`, `PASSWORD_RESET`, `CONFLICT_RESOLVE`, `EXPORT`, `ANONYMIZE`, `VALIDATE`).
- Ganchos em outros módulos (mínimos): `UserMeFactory` (identity) e `AnimalService` (registry) leem a nova porta
  `shared/integration/OpenConflictQuery`, implementada pelo sync, para `counters.openSyncConflicts` e `openConflicts`.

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
- A função `guard_append_only_record()` é criada em `060-health.sql`; a FK de `encounter_id` é criada condicionalmente
  (`to_regclass('encounter')`) e as de `rejected_by_conflict_id` entraram em `140-integration.sql`. Os testes de `version-rejected`
  usam um conflito real: duas correções da mesma versão (conflito `DIVERGENT_CORRECTION`) e S3 `CHOOSE_VERSION`.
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

## Autenticação: limite de taxa e sessão (ADR-021)

- Login: 20 falhas do mesmo IP (hash) em 15 min dão 429 `too-many-requests`; e-mail sem conta bloqueia na 5ª falha com o mesmo `account-locked` de uma conta real. "Esqueci a senha": 10 pedidos por IP e 3 e-mails por endereço por hora; o envio é assíncrono. Constantes em `identity/domain/Rules.kt` (`AuthRateLimit`, `LockoutPolicy`). O nginx limita `/auth/` a 10 r/min por IP.
- O JWT de acesso leva `sid` (família do refresh): logout, reuso de refresh, redefinição de senha e anonimização derrubam também o token de acesso.
- Testes de integração: cada chamada de `AbstractIntegrationTest` usa um IP de cliente único (`ip =` fixa um IP quando o teste quer o limite por IP). `CapturingEmailGateway.awaitTo/awaitTokenTo` esperam o e-mail assíncrono.
- A API recusa subir com `LIQUIBASE_CONTEXTS` contendo `dev` e `APP_URL` fora de localhost, e com `PSEUDONYMIZATION_SALT` de menos de 32 caracteres.
- Exportação: `ExportColumnGuardIntegrationTest` classifica toda coluna de texto das tabelas exportadas; coluna nova de texto precisa ser removida em `ExportRules` ou entrar na lista de permitidas do teste, com justificativa.

## timeline/dashboard/reports

Rotas (`/api/web/v1`): H1 `GET /animals/{id}/timeline`, H2 `GET /animals/{id}/series` (todos os perfis, S-TUTOR), B1
`GET /dashboard/today` (ADMIN, VET, OBSERVER), G1 `GET /reports/summary` (ADMIN, VET, OBSERVER, TUTOR) e G2
`GET /exports/clinical-records` (ADMIN, VET, TUTOR). Changelogs: `125-timeline-view.sql` (visão `animal_timeline_v`, modelo-dados §4) e
`140-integration.sql` (FKs adiadas entre módulos). Pacotes: `registry/timeline` (H1, H2) e `reports` (B1, G1, G2); ambos são
camadas de composição que chamam os serviços dos módulos donos.

Como funciona:
- H1: a visão entrega a página por `(event_at DESC, record_id DESC)` com cursor; `kinds` repetido ou em lista, `from` e `to`
  (AAAA-MM-DD, fuso `petlives.timezone`); limite padrão 4, máximo 50. Os blocos por tipo são os DTOs dos módulos donos
  (variante do perfil: observador sem tutor e sem identidade de autor TUTOR) mais `previousVersions` (da mais recente para a
  original; `correctionReason` e `correctedBy` vêm da versão que substituiu). Cadeias e detalhes são carregados em lote por tipo
  (uma consulta recursiva de ancestrais por tabela), sem N+1. Item `corrected` = alguma versão tem `previousVersionId`.
- H2: `type` obrigatório (`WEIGHT`, `TEMPERATURE`, `BCS`). Pontos = versões vigentes numéricas. Faixas do banco: peso adulto da raça
  a partir de `species.young_max_days + 1` (sem faixa antes disso e sem faixa quando a raça não tem peso); temperatura por grupo
  etário em `reference_range` (via retal); ECC `ideal_min..ideal_max` da escala da espécie.
- B1: contagens por escopo (animais `ACTIVE`, atendimentos da semana de segunda a domingo e de hoje, alertas ativos por gravidade);
  `lastSyncAt` = última `sync_operation` de usuários vinculados aos endereços do escopo; `syncConflicts.open` pela porta
  `OpenConflictQuery` (ADMIN todos, VET os próprios, OBSERVER 0); listas de até 5 vindas de V4, Q3 e F8; aderência de 7 dias
  com a mesma fórmula de F7 (`null` sem ocorrência vencida).
- G1: `from` e `to` obrigatórios (máx. 366 dias). TUTOR só `ANIMAL` ou `ADDRESS` (só os próprios animais), sem alertas e sem ambiente.
  `overdueAtEnd` usa o critério da agenda V4 com o último dia como "hoje"; gestações em aberto no fim seguem a regra de Q3 até o fim do período.
- G2: CSV UTF-8 com BOM (o Excel em português precisa dele), `;`, CRLF, decimal com vírgula, datas `dd/MM/aaaa HH:mm:ss` no fuso do
  sistema; texto que começa com `= + - @` ganha `'` (injeção de fórmula). Traz todas as versões (`versao_anterior_id`,
  `motivo_correcao`, `situacao_versao` = VIGENTE, SUBSTITUIDA ou PRETERIDA). Nunca sai dado de tutor: autor com perfil TUTOR vai sem
  nome, e observações, notas e texto livre ficam de fora. VET exporta só `created_by` = ele; ADMIN tudo; TUTOR só os próprios animais.

Decisões e lacunas (o contrato não fecha estes pontos):
- As colunas do CSV não estão no contrato; os cabeçalhos pt-BR foram definidos em `ClinicalExportService` (valores de enumeração saem
  como código). Sem limite de linhas: o arquivo é montado em memória (MVP).
- `ALERTS` no G2: TUTOR recebe 403 (alertas não são do tutor); VET só recebe alertas que nasceram de aferição, vacinação ou evento
  reprodutivo criado por ele, ou de atendimento dele (alerta é gerado pelo sistema, então `created_by` não serve).
- A visão `animal_timeline_v` fixa `America/Sao_Paulo` para converter `coat_history.changed_at` (data) em instante e tem a coluna extra
  `created_at` (usada em `receivedAt`). Mudar o fuso do sistema exige novo changelog.
- A aderência alimentar considera só animais `ACTIVE` e planos vigentes; G1 não limita a 90 dias como F7.
- `feedingExecution` na linha do tempo traz `foodName`, `plannedQuantity` e `unit` do item do plano (campos extras além do DTO do módulo).
- Simplificações: `clinical` passou a usar `JsonIn`, `ClinicalGuard.checkEventAt` e `AuthorshipFactory` de `shared/clinicalcommon`
  (removidos `BodyReader`, `EventTimes` e `ClinicalMapper.authorship`). `sameContent` de aferição e anamnese continua em `clinical`:
  compara o corpo com a linha, e `ContentCompare` compara valores de colunas.
