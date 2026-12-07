# Modelo de dados · PetLives

Fonte: `docs/requisitos.md` (§4, §5, §6, §9.6, §9.7), telas `docs/design/telas/*.png`, ADRs em `docs/decisoes.md`.
Banco: PostgreSQL 16. Migrações: Liquibase em SQL formatado (`--liquibase formatted sql`). Nomes de tabelas e colunas em inglês, `snake_case`, singular (ADR-003).
Os contratos HTTP que usam estas tabelas estão em `docs/contratos-api.md`. Todo enum citado aqui é a única definição; a API reutiliza os mesmos valores (em `UPPER_SNAKE_CASE`).

Sumário: 51 tabelas, 1 sequência global, 1 visão (`animal_timeline_v`), 3 funções de gatilho (`set_sync_columns`, `bump_catalog_version`, `forbid_clinical_update`).

---

## 1. Glossário pt-BR → inglês

| Termo (pt-BR) | Tabela / coluna / enum |
|---|---|
| Usuário | `app_user` |
| Perfil (Administrador, Veterinário, Observador, Tutor) | `app_user.profile` = `ADMIN`, `VET`, `OBSERVER`, `TUTOR` |
| Vínculo a empresa / a endereço | `user_company_link`, `user_address_link` |
| Escopo efetivo | empresas do vínculo ∩ endereços do vínculo (calculado, não armazenado) |
| Empresa (fazenda, organização) | `company` |
| Razão social / nome fantasia / documento | `company.legal_name` / `trade_name` / `document_number` |
| Endereço (local, propriedade, unidade) | `address` |
| CEP | `address.postal_code` |
| Tutor | `tutor` |
| Animal | `animal` |
| Espécie / raça | `species` / `breed` |
| Sem raça definida (SRD) / cruzamento | `animal.breed_kind` = `UNDEFINED` / `CROSSBREED` |
| Raças de origem (cruzamento) | `animal_breed_origin` |
| Pelagem (cor predominante, padrão, tipo de pelo) | `animal.coat_color_id`, `coat_pattern`, `hair_type`; catálogo `coat_color` |
| Resenha | `animal.markings_description` |
| Histórico de pelagem | `coat_history` |
| Identificação externa (microchip, brinco, tatuagem, registro genealógico, SISBOV) | `animal_identifier` |
| Genealogia / mãe / pai / genitor externo | `animal.mother_id`, `father_id`, `mother_external_*`, `father_external_*` |
| Atendimento | `encounter` |
| Aferição | `measurement` |
| Temperatura / FC / FR / pressão arterial / TPC / peso / ECC / hidratação / medida corporal | `measurement.type` = `TEMPERATURE` / `HEART_RATE` / `RESPIRATORY_RATE` / `BLOOD_PRESSURE` / `CRT` / `WEIGHT` / `BCS` / `HYDRATION` / `BODY_MEASUREMENT` |
| Método (balança, fita, visual; retal, auricular…) | `measurement.method` |
| Situação frente à referência ("Acima da ref.") | `measurement.reference_status` = `BELOW` / `WITHIN` / `ABOVE` / `NO_REFERENCE` |
| Observação ("Manter e anotar") | `measurement.note` |
| Momento do evento / momento do registro | `event_at` / `recorded_at` |
| Gravado offline | `recorded_offline` |
| Dispositivo de origem | `source_device` (enum, §2.3) |
| Versão anterior / motivo da correção / correção divergente | `previous_version_id` / `correction_reason` / `divergent_correction` |
| Anamnese / roteiro de anamnese | `anamnesis` / `anamnesis_template` |
| Vacina / protocolo de doses / vacinação | `vaccine` / `vaccine_dose_protocol` / `vaccination` |
| Lote / validade do lote | `vaccination.lot_number` / `lot_expiry_date` |
| Próxima dose prevista | `vaccination.next_dose_due_date` |
| Carência (leite, carne) | `vaccination.milk_withdrawal_days`, `meat_withdrawal_days`; orientação em `vaccine.withdrawal_note` |
| Contexto da aferição (repouso, pós-exercício, contenção, calor, pós-transporte) | `measurement.context` |
| Grupo etário / porte | `AgeGroup` (`NEONATE`,`YOUNG`,`ADULT`) / `SizeClass` (`SMALL`,`MEDIUM`,`LARGE`) |
| Fórmula de estimativa de peso | `weight_formula` |
| Parâmetro clínico (escala e índice ambiental) | `clinical_setting` |
| Índice ambiental | `environment_assessment.index_score`, `index_band` |
| Evento reprodutivo (cio, cobertura, inseminação, diagnóstico, parto, aborto, desmame) | `reproductive_event.type` = `HEAT`, `NATURAL_MATING`, `ARTIFICIAL_INSEMINATION`, `PREGNANCY_DIAGNOSIS`, `BIRTH`, `ABORTION`, `WEANING` |
| Previsão de parto | `reproductive_event.expected_birth_date` |
| Gestação média | `gestation_reference.mean_days` |
| Estado reprodutivo (vazia, coberta, gestante, parida, em lactação) | derivado: `EMPTY`, `BRED`, `PREGNANT`, `POSTPARTUM`, `LACTATING` (não armazenado) |
| Plano alimentar / versão / item | `feeding_plan` / `feeding_plan_version` / `feeding_plan_item` |
| Execução do plano (feito, parcial, não feito) | `feeding_execution.status` = `DONE` / `PARTIAL` / `NOT_DONE` |
| Aderência | calculada: execuções `DONE`+`PARTIAL` ÷ ocorrências previstas |
| Alimento | `food` |
| Avaliação ambiental / item do checklist | `environment_assessment` / `environment_assessment_item`; catálogo `environment_checklist_item` |
| Adequado / parcialmente adequado / inadequado | `ADEQUATE` / `PARTIAL` / `INADEQUATE` (+ `NOT_APPLICABLE`) |
| Faixa de referência | `reference_range` |
| Limite rígido | `hard_limit` |
| Regra de alerta | `alert_rule` |
| Escala de ECC | `bcs_scale` |
| Tabela de hidratação | `hydration_reference` |
| Medida corporal (tipo) | `body_measurement_type` |
| Predisposição racial | `breed_predisposition` |
| Campos de completude da ficha | `completeness_field` |
| Motivo de descarte | `dismiss_reason` |
| Sugestão de catálogo (veterinário "sugere") | `catalog_suggestion` |
| Alerta | `alert` |
| Severidade (informativo, atenção, crítico) | `INFO`, `WARNING`, `CRITICAL` |
| Estado do alerta (aberto, reconhecido, resolvido, descartado) | `OPEN`, `ACKNOWLEDGED`, `RESOLVED`, `DISMISSED` |
| Validado (pela equipe veterinária) / fonte | `validated` / `source` |
| Operação de sincronização (idempotência) | `sync_operation` |
| Conflito de sincronização | `sync_conflict` |
| Sequência do servidor | `server_seq` (sequência `global_server_seq`) |
| Exclusão lógica (tombstone) | `deleted_at` |
| Trilha de auditoria | `audit_log` |
| Execução de exportação para dados (RF-B09) | `data_export_run` |

---

## 2. Convenções

### 2.1 Colunas padrão (`STD`)
Toda entidade mutável tem:

| Coluna | Tipo | Nulo | Regra |
|---|---|---|---|
| `id` | `UUID` | não | PK. Aceita UUID v7 do cliente (ADR-005); servidor gera v7 quando ausente. |
| `created_at` | `TIMESTAMPTZ` | não | `DEFAULT now()`; horário do servidor na inserção (= "recebido em"). |
| `created_by` | `UUID` | sim | FK `app_user(id)`. Nulo só em seeds/jobs do sistema. Em registros clínicos é o **autor**. |
| `updated_at` | `TIMESTAMPTZ` | não | `DEFAULT now()`; atualizado a cada escrita. |
| `updated_by` | `UUID` | sim | FK `app_user(id)`. |
| `source_device` | `VARCHAR(20)` | não | enum §2.3. |
| `version` | `BIGINT` | não | `DEFAULT 1`; +1 a cada UPDATE (lock otimista e `baseVersion` do sync). |
| `deleted_at` | `TIMESTAMPTZ` | sim | exclusão lógica (tombstone). |
| `server_seq` | `BIGINT` | não | `nextval('global_server_seq')` em todo INSERT/UPDATE (gatilho). Índice próprio em toda tabela. |
| `server_txid` | `XID8` | não | `pg_current_xact_id()` no mesmo gatilho; usado pelo pull para não pular transações ainda abertas (ADR-012). |

Gatilho `set_sync_columns()` (`BEFORE INSERT OR UPDATE`, criado em `001-shared.sql`) define `server_seq`, `server_txid`, `updated_at` e, no UPDATE, `version = OLD.version + 1`. A aplicação não grava essas colunas.

Tabelas de log puro (`login_attempt`, `forgot_password_request`, `refresh_token`, `password_reset_token`, `sync_operation`, `audit_log`, `data_export_run`) **não** usam `STD` (não sincronizam): têm só as colunas listadas.

### 2.2 Colunas clínicas (`CLIN`)
Todo registro clínico (append-only, ADR-004 e regra de ouro 3) tem, além de `STD`:

| Coluna | Tipo | Nulo | Regra |
|---|---|---|---|
| `event_at` | `TIMESTAMPTZ` | não | quando ocorreu no animal. |
| `recorded_at` | `TIMESTAMPTZ` | não | quando foi digitado (relógio do aparelho, informado pelo cliente). |
| `recorded_offline` | `BOOLEAN` | não | `DEFAULT false`; cliente informa (selo "Offline" na linha do tempo). |
| `previous_version_id` | `UUID` | sim | FK para a mesma tabela. Preenchido só em correção. |
| `correction_reason` | `VARCHAR(500)` | sim | obrigatório quando `previous_version_id` não é nulo (`CHECK`). |
| `divergent_correction` | `BOOLEAN` | não | `DEFAULT false`; derivado: duas correções da mesma versão. |
| `rejected_by_conflict_id` | `UUID` | sim | FK `sync_conflict(id)`; derivado: versão preterida na resolução de correção divergente. |

Versão vigente de uma cadeia = linha que não é `previous_version_id` de nenhuma outra **e** `rejected_by_conflict_id IS NULL`. Índice em `previous_version_id` em toda tabela `CLIN`.
`CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL)`.
Registros clínicos nunca recebem `deleted_at` (a coluna existe por padrão, mas a aplicação recusa exclusão).

### 2.3 Enum `source_device`
`APP_ANDROID`, `APP_IOS`, `WEB_PORTAL`, `TUTOR_PORTAL`, `SYSTEM` (jobs e seeds).
Rótulos de exibição (pt-BR, no frontend): "App Android", "App iOS", "Portal web", "Portal do tutor", "Sistema". O backend define `WEB_PORTAL` ou `TUTOR_PORTAL` pelo perfil do usuário nas rotas web; nas rotas mobile usa o `platform` do cabeçalho `X-Device-Platform` (`ANDROID`/`IOS`).

### 2.4 Versões por campo nos cadastros (`FV`)
`company`, `address`, `tutor`, `animal` têm `field_versions JSONB NOT NULL DEFAULT '{}'` (ADR-009):

```json
{ "name": { "v": 7, "at": "2026-09-30T12:14:00Z", "by": "0192…" }, "birthDate": { "v": 3, "at": "…", "by": "…" } }
```
- Chave = nome do campo no DTO (camelCase). `v` = valor de `version` da linha na escrita que alterou o campo por último.
- Escrita com `baseVersion` B e conjunto de campos alterados F: para cada f ∈ F, se `field_versions[f].v > B` e o valor novo ≠ valor do servidor → **conflito** (grava `sync_conflict`, mantém o valor do servidor); senão aplica e grava `field_versions[f] = {v: version_nova, at, by}`.
- Campo ausente no JSON equivale a `v = 1` (criação).

### 2.5 Catálogos (`CAT`)
Todo catálogo tem `code VARCHAR(60)` (chave natural estável, usada pelo seed e pela semente clínica), `active BOOLEAN NOT NULL DEFAULT true`, além de `STD`.
Catálogos clínicos (`reference_range`, `hard_limit`, `alert_rule`, `bcs_scale`, `gestation_reference`, `hydration_reference`, `weight_formula`, `breed_predisposition`, `anamnesis_template`, `clinical_setting`) também têm (`CATV`):

| Coluna | Tipo | Nulo | Regra |
|---|---|---|---|
| `rule_version` | `INTEGER` | não | `DEFAULT 1`. Alterar valor clínico = nova linha com o mesmo `code` e `rule_version + 1`; a anterior recebe `active=false`, `retired_at`. |
| `retired_at` | `TIMESTAMPTZ` | sim | |
| `validated` | `BOOLEAN` | não | `DEFAULT false` (regra de ouro 6). |
| `validated_by` | `UUID` | sim | FK `app_user`. |
| `validated_at` | `TIMESTAMPTZ` | sim | |
| `source` | `VARCHAR(300)` | não | referência bibliográfica ou "decisoes-veterinarias.md#…". |

Unicidade: `UNIQUE (code, rule_version)` e índice parcial `UNIQUE (code) WHERE active` (catálogos com escopo por espécie usam `(species_id, code)`).
`rule_version` é distinto de `version` (lock otimista de `STD`). Registros clínicos e alertas referenciam o **id** da linha versionada, portanto a versão usada fica rastreada.
Qualquer escrita em catálogo incrementa `catalog_version.current_version` (gatilho `bump_catalog_version()`, criado em `040-catalog.sql`).

### 2.6 Unidades
SI, regra de ouro 8. Códigos de `unit`: `kg`, `degC`, `bpm`, `mpm`, `mmHg`, `s`, `cm`, `percent`, `score`, `g`, `mL`. A API só aceita a unidade SI do tipo (conversão é responsabilidade do cliente).

### 2.7 Tipos e índices gerais
- Texto curto: `VARCHAR(n)`; texto livre: `TEXT`. Datas sem hora: `DATE`. Valores clínicos: `NUMERIC(10,3)`.
- Enums como `VARCHAR` + `CHECK (col IN (…))` (evita `ALTER TYPE` em migração).
- Toda FK tem índice. Toda tabela sincronizável tem `INDEX (server_seq)`.
- Tabelas com escopo por endereço têm `address_id NOT NULL` (desnormalizado nas clínicas) e índice `(address_id, event_at DESC)` ou equivalente, para o filtro de escopo `address_id = ANY(:allowed)`.

---
## 3. Tabelas por módulo

Legenda: `STD`, `CLIN`, `FV`, `CAT`, `CATV` = blocos de colunas da seção 2. "N" = aceita nulo.

### 3.1 identity (`010-identity.sql`)

**`app_user`** · `STD`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `email` | `VARCHAR(254)` | não | único em `lower(email)` |
| `name` | `VARCHAR(150)` | não | |
| `password_hash` | `VARCHAR(100)` | não | BCrypt (ADR-006) |
| `profile` | `VARCHAR(10)` | não | `ADMIN`,`VET`,`OBSERVER`,`TUTOR`; um perfil por usuário |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`INACTIVE` |
| `tutor_id` | `UUID` | sim | FK `tutor`; obrigatório se `profile='TUTOR'`, nulo nos demais (`CHECK`); único parcial |
| `failed_login_count` | `INTEGER` | não | `DEFAULT 0` |
| `locked_until` | `TIMESTAMPTZ` | sim | bloqueio de 15 min após 5 falhas |
| `last_login_at` | `TIMESTAMPTZ` | sim | |
| `password_changed_at` | `TIMESTAMPTZ` | sim | tokens emitidos antes são inválidos |

Índices: `UNIQUE (lower(email))`, `UNIQUE (tutor_id) WHERE tutor_id IS NOT NULL`, `(profile)`.

**`user_company_link`** · `STD`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `user_id` | `UUID` | não | FK `app_user` |
| `company_id` | `UUID` | não | FK `company` |

`UNIQUE (user_id, company_id) WHERE deleted_at IS NULL`. Regra de aplicação: `ADMIN` 0 vínculos; `VET` ≥1; `OBSERVER` e `TUTOR` exatamente 1.

**`user_address_link`** · `STD`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `user_id` | `UUID` | não | FK `app_user` |
| `address_id` | `UUID` | não | FK `address`; o endereço deve pertencer a uma empresa vinculada ao usuário |

`UNIQUE (user_id, address_id) WHERE deleted_at IS NULL`. `VET`, `OBSERVER`, `TUTOR` ≥1.

**`refresh_token`** (log, sem `STD`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `UUID` | não | PK |
| `user_id` | `UUID` | não | FK `app_user` |
| `token_hash` | `CHAR(64)` | não | SHA-256 do token opaco; único |
| `family_id` | `UUID` | não | cadeia de rotação; reuso de token revogado revoga a família inteira |
| `device_id` | `VARCHAR(64)` | sim | id da instalação do app (mobile) |
| `source_device` | `VARCHAR(20)` | não | §2.3 |
| `issued_at` | `TIMESTAMPTZ` | não | |
| `expires_at` | `TIMESTAMPTZ` | não | `issued_at + 8 dias` |
| `revoked_at` | `TIMESTAMPTZ` | sim | |
| `replaced_by_id` | `UUID` | sim | FK `refresh_token` |

Índices: `UNIQUE (token_hash)`, `(user_id)`, `(family_id)`.

**`password_reset_token`** (log)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `UUID` | não | PK |
| `user_id` | `UUID` | não | FK |
| `token_hash` | `CHAR(64)` | não | único |
| `expires_at` | `TIMESTAMPTZ` | não | 1 h |
| `used_at` | `TIMESTAMPTZ` | sim | uso único |
| `created_at` | `TIMESTAMPTZ` | não | |

**`login_attempt`** (log; base do bloqueio e da auditoria de acesso)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `BIGSERIAL` | não | PK |
| `user_id` | `UUID` | sim | nulo se e-mail desconhecido |
| `email_hash` | `CHAR(64)` | não | HMAC do e-mail digitado (sem PII em claro) |
| `success` | `BOOLEAN` | não | |
| `ip_hash` | `CHAR(64)` | sim | HMAC do IP |
| `source_device` | `VARCHAR(20)` | não | |
| `attempted_at` | `TIMESTAMPTZ` | não | |

Índices `(user_id, attempted_at DESC)`, `(email_hash, attempted_at DESC)` e `(ip_hash, attempted_at DESC)` (015, limite de taxa, ADR-021). Retenção sugerida: 90 dias (job).

**`forgot_password_request`** (log, 015; base do limite de "esqueci a senha")
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `BIGSERIAL` | não | PK |
| `email_hash` | `CHAR(64)` | não | HMAC do e-mail digitado |
| `ip_hash` | `CHAR(64)` | sim | HMAC do IP |
| `requested_at` | `TIMESTAMPTZ` | não | |

Índices `(ip_hash, requested_at DESC)` e `(email_hash, requested_at DESC)`. Mesma retenção de `login_attempt`.

### 3.2 organization (`020-organization.sql`)

**`company`** · `STD`, `FV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `legal_name` | `VARCHAR(200)` | não | razão social |
| `trade_name` | `VARCHAR(200)` | sim | nome fantasia |
| `document_type` | `VARCHAR(4)` | sim | `CNPJ`,`CPF`,`OTHER` |
| `document_number` | `VARCHAR(30)` | sim | só dígitos; único parcial quando não nulo |
| `contact_email` | `VARCHAR(254)` | sim | |
| `contact_phone` | `VARCHAR(30)` | sim | |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`INACTIVE` |

Índices: `UNIQUE (document_type, document_number) WHERE document_number IS NOT NULL AND deleted_at IS NULL`, `(server_seq)`.

**`address`** · `STD`, `FV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `company_id` | `UUID` | não | FK `company` |
| `name` | `VARCHAR(150)` | não | identificação interna ("Clínica-escola Unisul, Pedra Branca") |
| `type` | `VARCHAR(20)` | não | `FARM`,`PRODUCTION_UNIT`,`LABORATORY`,`CLINIC`,`STUD_FARM`,`OTHER` |
| `street` | `VARCHAR(200)` | sim | |
| `number` | `VARCHAR(20)` | sim | |
| `complement` | `VARCHAR(100)` | sim | |
| `district` | `VARCHAR(100)` | sim | bairro |
| `city` | `VARCHAR(100)` | não | |
| `state` | `VARCHAR(3)` | não | UF |
| `country` | `CHAR(2)` | não | `DEFAULT 'BR'` |
| `postal_code` | `VARCHAR(10)` | sim | CEP; nunca exportado para dados |
| `latitude` | `NUMERIC(9,6)` | sim | exportação generaliza para 2 casas |
| `longitude` | `NUMERIC(9,6)` | sim | |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`INACTIVE` |

Índices: `(company_id)`, `(server_seq)`.

### 3.3 registry (`030-registry.sql`)

**`tutor`** · `STD`, `FV` · dados pessoais isolados (LGPD)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `company_id` | `UUID` | não | FK `company`; base do escopo do tutor (ADR-013) |
| `name` | `VARCHAR(150)` | não | PII |
| `phone` | `VARCHAR(30)` | sim | PII |
| `email` | `VARCHAR(254)` | sim | PII |
| `anonymized_at` | `TIMESTAMPTZ` | sim | RF-B12: ao anonimizar, `name='Tutor anonimizado'`, `phone=NULL`, `email=NULL` |
| `anonymized_by` | `UUID` | sim | FK `app_user` |

Anonimização (RF-B12) também apaga os valores PII do tutor gravados em `sync_conflict.server_value/client_value/resolved_value` e em `sync_operation.response` (entidade `tutor`), substituindo por `{"redacted":true}`; `audit_log` já não guarda esses valores.

Índices: `(company_id)`, `(lower(name))` com `pg_trgm` para busca `q`, `(server_seq)`.
Leitura só por serviços do módulo `registry`/`privacy`; observador nunca recebe colunas desta tabela. Visibilidade para VET: tutor com ao menos um animal no escopo, ou sem animais na empresa vinculada (ADR-013).

**`animal`** · `STD`, `FV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `name` | `VARCHAR(100)` | não | |
| `species_id` | `UUID` | não | FK `species` |
| `breed_kind` | `VARCHAR(12)` | não | `DEFINED`,`UNDEFINED` (SRD),`CROSSBREED` |
| `breed_id` | `UUID` | sim | FK `breed`, mesma espécie; obrigatório se `DEFINED`; se `UNDEFINED`, nulo ou a linha `SRD` da espécie; nulo se `CROSSBREED` |
| `sex` | `VARCHAR(8)` | não | `MALE`,`FEMALE`,`UNKNOWN` |
| `birth_date` | `DATE` | sim | |
| `birth_date_estimated` | `BOOLEAN` | não | `DEFAULT false` |
| `coat_color_id` | `UUID` | sim | FK `coat_color`; espelho do último `coat_history` |
| `coat_pattern` | `VARCHAR(100)` | sim | |
| `hair_type` | `VARCHAR(50)` | sim | |
| `markings_description` | `TEXT` | sim | resenha |
| `tutor_id` | `UUID` | sim | FK `tutor` (mesma empresa do endereço) |
| `address_id` | `UUID` | não | FK `address`; base do escopo |
| `mother_id` | `UUID` | sim | FK `animal`; fêmea, mesma espécie |
| `father_id` | `UUID` | sim | FK `animal`; macho, mesma espécie |
| `mother_external_name` | `VARCHAR(100)` | sim | genitor fora do sistema |
| `mother_external_registry` | `VARCHAR(60)` | sim | |
| `father_external_name` | `VARCHAR(100)` | sim | |
| `father_external_registry` | `VARCHAR(60)` | sim | |
| `birth_event_id` | `UUID` | sim | FK `reproductive_event` (parto que gerou a cria) |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`INACTIVE`,`DECEASED`; "Animais ativos" = `ACTIVE` e `deleted_at IS NULL` |
| `validated_by` | `UUID` | sim | FK `app_user` (VET valida cadastro feito pelo tutor) |
| `validated_at` | `TIMESTAMPTZ` | sim | |

`CHECK (mother_id IS NULL OR mother_external_name IS NULL)`, idem pai; `CHECK (mother_id <> id AND father_id <> id)`.
Regras de aplicação (§4.5.9): sem ciclo de ancestralidade (consulta recursiva até 10 gerações), sexo e espécie dos genitores, nascimento posterior ao dos genitores.
Índices: `(address_id, species_id) WHERE deleted_at IS NULL`, `(tutor_id)`, `(mother_id)`, `(father_id)`, `(lower(name))` trigram, `(server_seq)`.

**`animal_identifier`** · `STD` (cadastro; muda só `status`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK `animal` |
| `type` | `VARCHAR(20)` | não | `MICROCHIP`,`EAR_TAG`,`TATTOO`,`PEDIGREE_REGISTRY`,`SISBOV`,`NAME`,`OTHER` |
| `value` | `VARCHAR(60)` | não | microchip: 15 dígitos ISO 11784/11785; SISBOV: 15 dígitos |
| `applied_at` | `DATE` | sim | |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`LOST`,`REPLACED` |
| `replaced_by_id` | `UUID` | sim | FK `animal_identifier` |

Índices: `UNIQUE (type, value) WHERE type IN ('MICROCHIP','SISBOV') AND deleted_at IS NULL` (vale mesmo com status `LOST`/`REPLACED`, um chip nunca é reutilizado), `(animal_id)`, `(value)` para busca, `(server_seq)`.

**`coat_history`** · `STD` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK |
| `coat_color_id` | `UUID` | sim | FK `coat_color` |
| `coat_pattern` | `VARCHAR(100)` | sim | |
| `hair_type` | `VARCHAR(50)` | sim | |
| `markings_description` | `TEXT` | sim | |
| `changed_at` | `DATE` | não | data da alteração (ex.: tordilho) |
| `note` | `VARCHAR(500)` | sim | |

Índice `(animal_id, changed_at DESC)`. Inserir aqui atualiza as colunas de pelagem do `animal` na mesma transação.

**`animal_breed_origin`** · `STD` (raças de origem de cruzamento)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK; só para `breed_kind='CROSSBREED'` |
| `breed_id` | `UUID` | não | FK `breed`, mesma espécie |

`UNIQUE (animal_id, breed_id) WHERE deleted_at IS NULL`.

### 3.4 catalog (`040-catalog.sql`)

Fonte dos valores: `docs/semente-clinica.json` (v0.1.0, todos `validated=false`) e `docs/decisoes-veterinarias.md`. O seed `900-seed-catalog.sql` é gerado a partir do JSON e referencia linhas por `code` (nunca por UUID fixo). Quando a semente não traz `code`, o gerador cria um código determinístico (coluna "código gerado" abaixo); regerar o seed com o mesmo JSON produz os mesmos códigos.

| Chave da semente | Tabela | Código gerado quando ausente |
|---|---|---|
| `species` | `species` | — (`code` vem da semente: `DOG`,`CAT`,`RABBIT`,`BIRD`,`EQUINE`,`BOVINE`,`OVINE`,`CAPRINE`,`SWINE`) |
| `breeds` | `breed` | `slug(name)` maiúsculo, único por espécie (`GOLDEN_RETRIEVER`) |
| `referenceRanges` | `reference_range` | `REF-<speciesCode>-<quantity>-<ageGroup>[-<sizeClass>][-<route>]` |
| `hardLimits` | `hard_limit` | `HL-<quantity>-<speciesCode|ALL>` |
| `alertRules` | `alert_rule` | — (`code`, `version` da semente) |
| `bcsScales` | `bcs_scale` | — |
| `vaccines` (+ `doses`) | `vaccine` + `vaccine_dose_protocol` | dose: `<vaccineCode>-D<n>` |
| `gestation` | `gestation_reference` | `GEST-<speciesCode>[-<slug(breedName)>]` |
| `bodyMeasurements` | `body_measurement_type` | — (`code` por espécie) |
| `weightFormulas` | `weight_formula` | — |
| `breedPredispositions` | `breed_predisposition` | `PRED-<speciesCode>-<slug(breed)>-<n>` |
| `anamnesis` | `anamnesis_template` | `ANAMNESIS-DEFAULT` (`rule_version` = `anamnesis.version`) |
| `environmentChecklist.items` | `environment_checklist_item` | — |
| `environmentChecklist.scale` e `.index` | `clinical_setting` (`ENVIRONMENT_SCALE`, `ENVIRONMENT_INDEX`) | — |
| `dismissReasons` (lista de textos) | `dismiss_reason` | `DR-01`…`DR-13` na ordem da lista |
| `hydrationTable` | `hydration_reference` | `HYD-01`…`HYD-06` em ordem de `minPercent` |
| `completenessFields` (lista de textos) | `completeness_field` | `CF-01`…`CF-20` na ordem |
| `foods` | `food` | `slug(name)` maiúsculo |
| `meta.*Rule` | regras do motor (código) + `clinical_setting` quando numéricas | — |

Enum `Quantity` (grandeza, igual ao da semente): `TEMPERATURE`, `HEART_RATE`, `RESPIRATORY_RATE`, `RESPIRATORY_PATTERN`, `SYSTOLIC_BP`, `DIASTOLIC_BP`, `MEAN_BP`, `CRT`, `WEIGHT`, `BCS`, `HYDRATION_PERCENT`, `BODY_MEASUREMENT`, `AMBIENT_TEMPERATURE`, `ENVIRONMENT_INDEX`, `ENVIRONMENT_ITEM`.
Enum `AgeGroup`: `NEONATE` (idade ≤ `species.neonate_max_days`), `YOUNG` (≤ `young_max_days`), `ADULT` (demais ou sem data de nascimento). Enum `SizeClass`: `SMALL`, `MEDIUM`, `LARGE` (por `species.size_class_rule`).

**`catalog_version`** (linha única; sem `STD`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `SMALLINT` | não | PK, `CHECK (id = 1)` |
| `current_version` | `BIGINT` | não | incrementado por gatilho em qualquer escrita de catálogo |
| `seed_version` | `VARCHAR(20)` | sim | `meta.version` da semente aplicada |
| `updated_at` | `TIMESTAMPTZ` | não | |

**`clinical_setting`** · `STD`, `CAT`, `CATV` (parâmetros clínicos que não são linha de tabela)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `ENVIRONMENT_SCALE` (`[{value,label,points}]`), `ENVIRONMENT_INDEX` (`{bands:[{min,label}], minimumItemsForIndex}`) |
| `value` | `JSONB` | não | |
| `description` | `VARCHAR(500)` | sim | |

**`species`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | único |
| `name` | `VARCHAR(80)` | não | pt-BR singular ("Cão") |
| `name_plural` | `VARCHAR(80)` | sim | "cães" (cartão "131 cães · 54 gatos"); preenchido pelo gerador do seed; fallback = `name` |
| `scientific_name` | `VARCHAR(120)` | sim | |
| `bcs_scale_code` | `VARCHAR(60)` | sim | escala padrão (`bcs_scale.code`) |
| `neonate_max_days` | `INTEGER` | sim | limite de `NEONATE` |
| `young_max_days` | `INTEGER` | sim | limite de `YOUNG` |
| `uses_size_class` | `BOOLEAN` | não | `DEFAULT false` |
| `size_class_rule` | `JSONB` | sim | `{"basis":"ADULT_WEIGHT_OF_BREED_ELSE_CURRENT_WEIGHT","SMALL":{"maxKg":10},…}`; `minKg` inclusivo, `maxKg` exclusivo |
| `vaccine_alert_lead_days` | `INTEGER` | sim | antecedência do VAC-AGENDA-01 |
| `bp_alerts_enabled` | `BOOLEAN` | não | `DEFAULT false` (regras de pressão só se `true`) |
| `display_order` | `INTEGER` | não | |
| `validated`, `validated_by`, `validated_at`, `source` | | | como `CATV`, sem `rule_version` |

**`breed`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `species_id` | `UUID` | não | FK; `UNIQUE (species_id, code)` |
| `code` | `VARCHAR(60)` | não | gerado; linhas "Sem raça definida…" da semente recebem `SRD` |
| `name` | `VARCHAR(100)` | não | |
| `brachycephalic` | `BOOLEAN` | não | `DEFAULT false` (`params.breedFlag`) |
| `adult_weight_min_kg` | `NUMERIC(10,3)` | sim | faixa de peso da raça (gráfico 3A e "ref. da raça 29 a 34 kg"); base do porte |
| `adult_weight_max_kg` | `NUMERIC(10,3)` | sim | |
| `validated`, `validated_by`, `validated_at`, `source` | | | |

**`coat_color`** · `STD`, `CAT` (cor predominante por espécie, §4.5.8; a semente ainda não traz linhas: cadastro pelo admin)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `species_id` | `UUID` | não | FK; `UNIQUE (species_id, code)` |
| `code` | `VARCHAR(60)` | não | |
| `name` | `VARCHAR(80)` | não | "Dourada", "Tordilha" |

**`vaccine`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | único (`V8_V10`, …) |
| `name` | `VARCHAR(200)` | não | |
| `species_id` | `UUID` | não | FK |
| `core` | `BOOLEAN` | não | essencial |
| `generates_schedule` | `BOOLEAN` | não | `false` → não calcula próxima dose nem agenda |
| `booster_interval_days` | `INTEGER` | sim | reforço após a última dose da série e entre reforços |
| `withdrawal_note` | `VARCHAR(500)` | sim | orientação de carência (VET-17) |
| `notes` | `TEXT` | sim | |
| `validated`, `validated_by`, `validated_at`, `source` | | | |

`active=false` = vacina inativa (aftosa, leishmaniose; VET-16).

**`vaccine_dose_protocol`** · `STD`, `CAT` (doses da série; substituídas junto com a vacina)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `vaccine_id` | `UUID` | não | FK |
| `code` | `VARCHAR(60)` | não | `<vaccineCode>-D<n>` |
| `dose_number` | `INTEGER` | não | ordem na série; `UNIQUE (vaccine_id, dose_number) WHERE active` |
| `label` | `VARCHAR(80)` | não | "1ª dose", "Reforço de 26 semanas" |
| `age_weeks` | `INTEGER` | sim | idade recomendada |
| `interval_days_from_previous` | `INTEGER` | sim | |

**`food`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | único (gerado) |
| `name` | `VARCHAR(150)` | não | "Ração seca adulto" |
| `default_unit` | `VARCHAR(10)` | não | `g`,`kg`,`mL` (`unit` da semente) |
| `category` | `VARCHAR(20)` | sim | opcional (`DRY_FOOD`,`WET_FOOD`,`THERAPEUTIC`,`FORAGE`,`CONCENTRATE`,`SUPPLEMENT`,`OTHER`) |
| `species_id` | `UUID` | sim | nulo = qualquer espécie |

**`reference_range`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(80)` | não | gerado |
| `species_id` | `UUID` | não | FK |
| `age_group` | `VARCHAR(8)` | não | `AgeGroup` |
| `size_class` | `VARCHAR(6)` | sim | `SizeClass`; nulo = qualquer porte |
| `temperature_route` | `VARCHAR(10)` | sim | `RECTAL`,`CLOACAL`; só para `TEMPERATURE` |
| `quantity` | `VARCHAR(30)` | não | na semente: `TEMPERATURE`,`HEART_RATE`,`RESPIRATORY_RATE`,`SYSTOLIC_BP`,`CRT` |
| `min_value` | `NUMERIC(10,3)` | sim | |
| `max_value` | `NUMERIC(10,3)` | sim | |
| `unit` | `VARCHAR(10)` | não | SI |

Seleção (`meta.rangeFallbackRule`): grupo etário do animal no `event_at` → porte (se a espécie usa porte) → via. `YOUNG` sem linha usa `ADULT`; `NEONATE` sem linha = sem faixa (`NO_REFERENCE`). Faixa de peso não está nesta tabela: vem de `breed.adult_weight_*` (curvas de crescimento: pós-MVP).
Índice `(species_id, quantity, age_group) WHERE active`.

**`hard_limit`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | gerado |
| `species_id` | `UUID` | sim | nulo = global; linha da espécie substitui a global da mesma grandeza |
| `quantity` | `VARCHAR(30)` | não | `Quantity` |
| `min_value` | `NUMERIC(10,3)` | sim | |
| `min_exclusive` | `BOOLEAN` | não | `DEFAULT false` (peso "> 0 kg") |
| `max_value` | `NUMERIC(10,3)` | sim | |
| `unit` | `VARCHAR(10)` | não | |
| `suggestion_divisors` | `INTEGER[]` | não | `DEFAULT '{10}'`; valor ÷ 10 dentro do limite → `suggestion` (398 → 39,8). Peso: `{10,100,1000}` desde a v2 (`901`, REV-04), com a sugestão condicionada a peso anterior vigente (±30 %) |

`UNIQUE (quantity, species_id) WHERE active` (com `species_id` nulo tratado por índice parcial próprio).

**`alert_rule`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `TEMP-REF-01`, `FC-EQU-02`, `PESO-CAN-01`, `VAC-AGENDA-01`… |
| `name` | `VARCHAR(150)` | não | |
| `type` | `VARCHAR(10)` | não | `RANGE`,`TREND`,`SCHEDULE` |
| `severity` | `VARCHAR(10)` | não | `INFO`,`WARNING`,`CRITICAL` |
| `species_id` | `UUID` | sim | nulo = todas |
| `quantity` | `VARCHAR(30)` | sim | `Quantity` |
| `params` | `JSONB` | não | gravado como na semente (abaixo) |
| `description` | `VARCHAR(500)` | não | pt-BR, exibida na central de alertas |

Vocabulário de `params` (definido pela semente; o motor valida e recusa chave desconhecida):
- `RANGE` numérica: `operator` (`>`,`>=`,`<`,`<=`) + `threshold`, com `above`/`below` opcionais (faixa intermediária); ou `comparison` = `ABOVE_REFERENCE`|`BELOW_REFERENCE` (usa `reference_range`). Filtros: `ageGroups`, `temperatureRoutes`, `breedFlag` (`brachycephalic`), `excludeSpecies`, `scaleCode` (ECC). Pressão: `useMeanOfReadings`, `discardFirstReading`. Rebaixamento: `downgradeToOnContext: {severity, contexts[]}`. Ordenação: `priority` (`HIGH`).
- `RANGE` com `kind`: `COMPOSITE` (`window: SAME_ATTENDANCE`, `all: [{quantity, operator, threshold}]`; ou índice ambiental `operator`/`threshold`), `CATEGORICAL` (`anyOf: [{field, values}]`; ambiente: `anyItemCodes`, `value`).
- `TREND`: `windowDays`, `compareTo` (`MAX_WEIGHT_IN_WINDOW`), `minMeasurements`, `sameMethodOnly`, `excludeMethods`, `excludeAgeGroups`, `excludeDaysAfterParturition` (a partir do último `BIRTH`/`ABORTION`; pesagens anteriores ao evento não são base para as posteriores, REV-06), `lossPercent`, `below`.
- Transversais: `supersedes` (lista de códigos de regra substituídos no mesmo atendimento/animal; ao disparar, resolve os alertas abertos delas com a nota "Substituído por <código>", REV-11) e `recommendedReadings` (só o texto do alerta de pressão: "(n leituras)" quando há menos que o recomendado, REV-13).
- `SCHEDULE`: `event` (`VACCINE_NEXT_DOSE_DUE`, `EXPECTED_PARTURITION`, `FEEDING_OCCURRENCE`), `daysBeforeSource`/`defaultDaysBefore`, `daysAfter`, `daysAfterSource`, `hoursAfterScheduled`.

Substituição (decisão de contrato para a dependência 4 da semente, ADR-018): na mesma aferição (ou atendimento, em `COMPOSITE`) e grandeza, só vira alerta a regra de maior severidade efetiva; empate → `priority=HIGH` (regras de raça) vence a genérica. A substituição explícita entre regras distintas (REV-11) usa o parâmetro `supersedes` em `params`, sem coluna própria.

**`bcs_scale`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `DOG_1_9` |
| `species_id` | `UUID` | não | `UNIQUE (species_id, aptitude) WHERE active` |
| `aptitude` | `VARCHAR(20)` | sim | ex.: leite/corte em bovinos; nulo = única |
| `name` | `VARCHAR(120)` | não | |
| `min_score` / `max_score` | `NUMERIC(4,2)` | não | |
| `step` | `NUMERIC(3,2)` | não | |
| `ideal_min` / `ideal_max` | `NUMERIC(4,2)` | não | "Ideal: 4 a 5 de 9" |
| `low_warning` / `low_critical` / `high_warning` / `high_critical` | `NUMERIC(4,2)` | sim | limiares informativos (as regras ECC-* é que disparam) |

**`gestation_reference`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | gerado |
| `species_id` | `UUID` | não | FK |
| `breed_id` | `UUID` | sim | override por raça (Nelore); precedência sobre a linha da espécie |
| `mean_days` | `INTEGER` | não | "dia 331 de 340" |
| `min_days` / `max_days` | `INTEGER` | sim | `rangeMin`/`rangeMax` |
| `alert_days_before` | `INTEGER` | sim | PARTO-AGENDA-01 |
| `overdue_after_days` | `INTEGER` | sim | PARTO-AGENDA-02 |
| `postpartum_days` | `INTEGER` | sim | duração do estado `POSTPARTUM`; ausente na semente v0.1.0 (nulo → estado vai direto a `LACTATING`); preenchido pela versão 2 da semente (`901`, REV-07) |
| `lactation_max_days` | `INTEGER` | sim | `CHECK > 0`; dias após o parto em que o estado deixa de ser `LACTATING` e volta a `EMPTY` (REV-07, `041-gestation-lactation.sql`); nulo = sem limite. Somente leitura nos DTOs do catálogo |
| `notes` | `VARCHAR(500)` | sim | |

`UNIQUE (species_id, breed_id) WHERE active` (nulo por índice parcial).

**`body_measurement_type`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `species_id` | `UUID` | não | FK; `UNIQUE (species_id, code)` |
| `code` | `VARCHAR(60)` | não | `HEIGHT_WITHERS`, `HEART_GIRTH`, `BODY_LENGTH`… |
| `name` | `VARCHAR(100)` | não | |
| `unit` | `VARCHAR(10)` | não | `cm` |
| `notes` | `VARCHAR(300)` | sim | |
| `validated` | `BOOLEAN` | não | |

**`weight_formula`** · `STD`, `CAT`, `CATV` (estimativa de peso, apoio informativo, VET-06)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `EQU-CARROLL-HUNTINGTON` |
| `species_id` | `UUID` | não | FK |
| `expression` | `VARCHAR(200)` | não | `HEART_GIRTH^2 * BODY_LENGTH / 11900` (variáveis = `body_measurement_type.code`); avaliada por parser restrito (+ − × ÷ ^), nunca `eval` |
| `unit` | `VARCHAR(10)` | não | `kg` |
| `applicability` | `VARCHAR(500)` | sim | |
| `expected_error_percent` | `NUMERIC(5,2)` | sim | |

**`breed_predisposition`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(80)` | não | gerado |
| `breed_id` | `UUID` | não | FK (resolvido por espécie + nome) |
| `condition` | `VARCHAR(200)` | não | |
| `related_quantity` | `VARCHAR(30)` | sim | `Quantity` |
| `alert_rule_code` | `VARCHAR(60)` | sim | |

**`anamnesis_template`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `ANAMNESIS-DEFAULT` |
| `species_id` | `UUID` | sim | nulo = roteiro geral (único na semente) |
| `sections` | `JSONB` | não | igual à semente: `[{"code":"COMPLAINT","title":"Queixa principal","fields":[{"code":"REASON","label":"…","type":"TEXT|SELECT|MULTISELECT|BOOLEAN|NUMBER","options":[…]}]}]` |

**`environment_checklist_item`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `WATER_QUALITY`… |
| `group_label` | `VARCHAR(60)` | não | "Água" (`group` da semente) |
| `label` | `VARCHAR(200)` | não | |
| `critical` | `BOOLEAN` | não | itens críticos (AMB-CRIT-01) |
| `display_order` | `INTEGER` | não | ordem da semente |
| `validated` | `BOOLEAN` | não | |

**`dismiss_reason`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `DR-01`… |
| `label` | `VARCHAR(200)` | não | texto da semente |
| `requires_note` | `BOOLEAN` | não | `true` só para "Outro (descrever…)" |
| `display_order` | `INTEGER` | não | |

**`hydration_reference`** · `STD`, `CAT`, `CATV`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `HYD-01`… |
| `min_percent` | `NUMERIC(4,1)` | não | |
| `max_percent` | `NUMERIC(4,1)` | sim | nulo = sem teto |
| `signs` | `VARCHAR(300)` | não | texto exibido |
| `rule` | `JSONB` | sim | critérios da sugestão (`{"skinTurgor":"DECREASED","crtMinSeconds":2,"crtMaxSeconds":3}`); faixa de choque não tem regra (nunca sugerida, VET-25) |

**`completeness_field`** · `STD`, `CAT`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `code` | `VARCHAR(60)` | não | `CF-01`… |
| `entity` | `VARCHAR(15)` | não | `ANIMAL`,`ENCOUNTER`,`ANAMNESIS`,`MEASUREMENT`,`VACCINATION` (prefixo do texto da semente; `attendance` → `ENCOUNTER`) |
| `field_path` | `VARCHAR(100)` | não | parte antes do espaço (`animal.birthDate`, `measurement.WEIGHT`, `anamnesis.MAIN_COMPLAINT`) |
| `label` | `VARCHAR(200)` | não | texto completo da semente |
| `weight` | `INTEGER` | não | `DEFAULT 1` |

**`catalog_suggestion`** · `STD` (veterinário "sugere", §4.1)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `catalog` | `VARCHAR(30)` | não | `SPECIES`,`BREED`,`COAT_COLOR`,`VACCINE`,`FOOD`,`REFERENCE_RANGE`,`HARD_LIMIT`,`ALERT_RULE` |
| `target_id` | `UUID` | sim | linha existente, quando é proposta de alteração |
| `payload` | `JSONB` | não | mesmo formato do DTO de criação do catálogo |
| `justification` | `VARCHAR(1000)` | não | |
| `status` | `VARCHAR(10)` | não | `PENDING`,`ACCEPTED`,`REJECTED` |
| `reviewed_by` | `UUID` | sim | FK `app_user` (ADMIN) |
| `reviewed_at` | `TIMESTAMPTZ` | sim | |
| `review_note` | `VARCHAR(1000)` | sim | |

Índice `(status, created_at)`.

### 3.5 clinical (`050-clinical.sql`)

**`encounter`** · `STD` (agrupador; fluxo `OPEN → FINISHED`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK |
| `address_id` | `UUID` | não | FK; endereço do animal no momento da abertura (escopo) |
| `vet_id` | `UUID` | não | FK `app_user` (perfil `VET`) |
| `reason` | `VARCHAR(300)` | sim | motivo |
| `notes` | `TEXT` | sim | observação geral / condutas |
| `status` | `VARCHAR(10)` | não | `OPEN`,`FINISHED` |
| `started_at` | `TIMESTAMPTZ` | não | momento do evento (início) |
| `finished_at` | `TIMESTAMPTZ` | sim | |
| `recorded_at` | `TIMESTAMPTZ` | não | |
| `recorded_offline` | `BOOLEAN` | não | |

Enquanto `OPEN`, `reason` e `notes` são editáveis (lock otimista por `version`). Após `FINISHED` o atendimento é imutável; aferições e anamnese continuam corrigíveis por nova versão.
Finalizar exige ≥1 `measurement` ou `anamnesis` vigente, ou `notes` não vazio (§4.3).
Índices: `(animal_id, started_at DESC)`, `(address_id, started_at DESC)`, `(vet_id, started_at DESC)`, `(server_seq)`.

**`measurement`** · `STD`, `CLIN` · append-only (ADR-004)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `encounter_id` | `UUID` | não | FK `encounter` |
| `animal_id` | `UUID` | não | FK (desnormalizado) |
| `address_id` | `UUID` | não | FK (desnormalizado, escopo) |
| `type` | `VARCHAR(30)` | não | `TEMPERATURE`,`HEART_RATE`,`RESPIRATORY_RATE`,`BLOOD_PRESSURE`,`CRT`,`WEIGHT`,`BCS`,`HYDRATION`,`BODY_MEASUREMENT` |
| `numeric_value` | `NUMERIC(10,3)` | sim | valor principal (pressão: média sistólica; hidratação: % confirmado; ECC: escore) |
| `unit` | `VARCHAR(10)` | não | SI do tipo |
| `method` | `VARCHAR(30)` | sim | por tipo, tabela abaixo; obrigatório para `WEIGHT` e `TEMPERATURE` (via) |
| `context` | `VARCHAR(20)` | não | `DEFAULT 'REST'`; `REST`,`POST_EXERCISE`,`RESTRAINT_STRESS`,`HOT_ENVIRONMENT`,`POST_TRANSPORT` (VET-02: fora de repouso, regras com `downgradeToOnContext` rebaixam WARNING → INFO) |
| `details` | `JSONB` | não | `DEFAULT '{}'`; campos específicos, tabela abaixo |
| `note` | `VARCHAR(1000)` | sim | observação livre ("Manter e anotar") |
| `reference_status` | `VARCHAR(14)` | não | `BELOW`,`WITHIN`,`ABOVE`,`NO_REFERENCE`,`NOT_COMPARABLE` (via auricular/outra: "via não comparável"); calculado pelo servidor |
| `age_group` | `VARCHAR(8)` | não | grupo etário no `event_at` (fotografia usada na seleção de faixa e regras) |
| `reference_range_id` | `UUID` | sim | FK `reference_range` (linha versionada usada) |
| `body_measurement_type_id` | `UUID` | sim | FK; obrigatório se `type='BODY_MEASUREMENT'` |

Métodos e `details` por tipo (unidade SI):

| `type` | `unit` | `method` | `details` |
|---|---|---|---|
| `TEMPERATURE` | `degC` | `RECTAL`,`CLOACAL`,`AURICULAR`,`OTHER` | `{ambientTemperatureC?}` |
| `HEART_RATE` | `bpm` | `AUSCULTATION`,`PULSE_PALPATION`,`MONITOR` | `{rhythm: REGULAR|IRREGULAR?, countSeconds?, rawCount?}` |
| `RESPIRATORY_RATE` | `mpm` | `OBSERVATION`,`AUSCULTATION` | `{respiratoryPattern?: NORMAL|TACHYPNEA|DYSPNEA|ABDOMINAL|OPEN_MOUTH|PANTING, respiratoryNoise?: NONE|STRIDOR|STERTOR|WHEEZE|CRACKLES, countSeconds?, rawCount?}` (campos lidos pelas regras `CATEGORICAL`) |
| `BLOOD_PRESSURE` | `mmHg` | `DOPPLER`,`OSCILLOMETRIC` | `{readings:[{systolic, diastolic?, mean?}], diastolic?, mean?, site: LIMB|TAIL, limb?, cuffSizeCm?, position?, classification?}`; servidor calcula `numeric_value` = média sistólica descartando a 1ª leitura (se ≥2) |
| `CRT` | `s` | — | `{}` |
| `WEIGHT` | `kg` | `SCALE`,`WEIGHT_TAPE`,`VISUAL_ESTIMATE`,`FORMULA` | `{weightFormulaCode?, inputs?:{HEART_GIRTH, BODY_LENGTH}}` (obrigatórios em `FORMULA`) |
| `BCS` | `score` | — | `{bcsScaleCode, scaleMax}` |
| `HYDRATION` | `percent` | — | `{skinTurgor?: NORMAL|DECREASED|MARKEDLY_DECREASED, mucousMembranes?: MOIST|TACKY|DRY, crtSeconds?, enophthalmos?: boolean, suggestedPercent, hydrationReferenceCode, deficitMl?} (sinais opcionais = "não avaliado", REV-02/03)` |
| `BODY_MEASUREMENT` | `cm` | — | `{}` |

Grandezas alimentadas por cada aferição (usadas por `hard_limit`, `reference_range` e `alert_rule.quantity`):

| Origem | `Quantity` |
|---|---|
| `TEMPERATURE.numeric_value` | `TEMPERATURE` |
| `TEMPERATURE.details.ambientTemperatureC` | `AMBIENT_TEMPERATURE` (só limite rígido) |
| `HEART_RATE.numeric_value` | `HEART_RATE` |
| `RESPIRATORY_RATE.numeric_value` | `RESPIRATORY_RATE` |
| `RESPIRATORY_RATE.details.respiratoryPattern`/`respiratoryNoise` | `RESPIRATORY_PATTERN` (regras `CATEGORICAL`) |
| `BLOOD_PRESSURE.numeric_value` e cada `details.readings[].systolic` | `SYSTOLIC_BP` |
| `BLOOD_PRESSURE.details.diastolic`/`readings[].diastolic` | `DIASTOLIC_BP` |
| `BLOOD_PRESSURE.details.mean`/`readings[].mean` | `MEAN_BP` |
| `CRT.numeric_value` | `CRT` |
| `HYDRATION.numeric_value` | `HYDRATION_PERCENT` |
| `HYDRATION.details.crtSeconds` | `CRT` |
| `WEIGHT.numeric_value` | `WEIGHT` |
| `BCS.numeric_value` | `BCS` |
| `BODY_MEASUREMENT.numeric_value` | `BODY_MEASUREMENT` |
| `environment_assessment.index_score` / itens | `ENVIRONMENT_INDEX` / `ENVIRONMENT_ITEM` |

Índices: `(animal_id, type, event_at DESC)`, `(encounter_id)`, `(address_id, event_at DESC)`, `(previous_version_id)`, `(server_seq)`.

**`anamnesis`** · `STD`, `CLIN` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `encounter_id` | `UUID` | não | FK |
| `animal_id` | `UUID` | não | FK |
| `address_id` | `UUID` | não | FK |
| `template_id` | `UUID` | não | FK `anamnesis_template` (linha versionada) |
| `template_version` | `INTEGER` | não | cópia de `rule_version` |
| `answers` | `JSONB` | não | `{ "<sectionCode>": { "<fieldCode>": valor } }` |
| `free_text` | `TEXT` | sim | |

Índices: `(animal_id, event_at DESC)`, `(encounter_id)`, `(previous_version_id)`, `(server_seq)`.

### 3.6 health (`060-health.sql`)

**`vaccination`** · `STD`, `CLIN` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK |
| `address_id` | `UUID` | não | FK |
| `encounter_id` | `UUID` | sim | FK (pode ser registrada fora de atendimento) |
| `vaccine_id` | `UUID` | não | FK |
| `dose_protocol_id` | `UUID` | sim | FK `vaccine_dose_protocol` |
| `dose_kind` | `VARCHAR(15)` | não | `SERIES_DOSE` (exige `dose_protocol_id`), `BOOSTER` (reforço periódico, `booster_interval_days`) |
| `milk_withdrawal_days` | `INTEGER` | sim | carência registrada na aplicação (VET-17) |
| `meat_withdrawal_days` | `INTEGER` | sim | |
| `manufacturer` | `VARCHAR(120)` | sim | |
| `lot_number` | `VARCHAR(40)` | não | |
| `lot_expiry_date` | `DATE` | sim | |
| `route` | `VARCHAR(20)` | sim | `SC`,`IM`,`INTRANASAL`,`ORAL`,`OTHER` |
| `body_site` | `VARCHAR(80)` | sim | local de aplicação |
| `responsible_vet_id` | `UUID` | não | FK `app_user` |
| `next_dose_due_date` | `DATE` | sim | calculada: próxima dose da série (`interval_days_from_previous`, ou `age_weeks` a partir do nascimento se o intervalo for nulo); após a última dose da série ou reforço, `+ booster_interval_days`; nula se `generates_schedule=false`. Ajustável pelo VET |
| `next_dose_adjusted` | `BOOLEAN` | não | `DEFAULT false` |

`event_at` = data/hora da aplicação.
Agenda sanitária = vacinação vigente mais recente por `(animal_id, vaccine_id)` com `next_dose_due_date` não nulo e sem aplicação posterior.
Índices: `(animal_id, vaccine_id, event_at DESC)`, `(vaccine_id, lot_number)` (rastreio por lote), `(address_id, next_dose_due_date)`, `(previous_version_id)`, `(server_seq)`.

### 3.7 reproduction (`070-reproduction.sql`)

**`reproductive_event`** · `STD`, `CLIN` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK (a fêmea, exceto `HEAT`/`WEANING` que valem para qualquer sexo coerente) |
| `address_id` | `UUID` | não | FK |
| `encounter_id` | `UUID` | sim | FK |
| `type` | `VARCHAR(30)` | não | `HEAT`,`NATURAL_MATING`,`ARTIFICIAL_INSEMINATION`,`PREGNANCY_DIAGNOSIS`,`BIRTH`,`ABORTION`,`WEANING` |
| `sire_animal_id` | `UUID` | sim | FK `animal` (macho, mesma espécie) |
| `sire_external_name` | `VARCHAR(100)` | sim | |
| `sire_external_registry` | `VARCHAR(60)` | sim | |
| `semen_code` | `VARCHAR(60)` | sim | inseminação |
| `technician_name` | `VARCHAR(150)` | sim | técnico responsável quando não é usuário |
| `diagnosis_method` | `VARCHAR(20)` | sim | `PALPATION`,`ULTRASOUND`,`OTHER` |
| `diagnosis_result` | `VARCHAR(10)` | sim | `POSITIVE`,`NEGATIVE` |
| `gestational_age_days` | `INTEGER` | sim | estimada no diagnóstico |
| `expected_birth_date` | `DATE` | sim | cobertura/IA: `event_at + mean_days`; diagnóstico positivo: `event_at + mean_days − gestational_age_days` |
| `gestation_reference_id` | `UUID` | sim | FK (linha versionada usada no cálculo) |
| `birth_type` | `VARCHAR(12)` | sim | `EUTOCIC`,`DYSTOCIC`,`CESAREAN` |
| `offspring_total` | `INTEGER` | sim | |
| `offspring_alive` | `INTEGER` | sim | |
| `offspring_stillborn` | `INTEGER` | sim | |
| `note` | `VARCHAR(1000)` | sim | |

Crias vivas cadastradas a partir do parto criam `animal` com `mother_id`, `father_id` (ou externo), `species_id`, `address_id` herdados e `birth_event_id`.
Estado reprodutivo (derivado, nunca armazenado; só fêmeas, machos = `NOT_APPLICABLE`). Considera o evento vigente mais recente entre `NATURAL_MATING`, `ARTIFICIAL_INSEMINATION`, `PREGNANCY_DIAGNOSIS`, `BIRTH`, `ABORTION`, `WEANING`:
- nenhum, `ABORTION`, diagnóstico `NEGATIVE` ou `WEANING` → `EMPTY`;
- `NATURAL_MATING`/`ARTIFICIAL_INSEMINATION` → `BRED`;
- diagnóstico `POSITIVE` → `PREGNANT`;
- `BIRTH` há até `postpartum_days` dias → `POSTPARTUM`; depois disso, sem `WEANING` → `LACTATING`, exceto (REV-07): espécie listada em `clinical_setting` `LACTATION_REQUIRES_OFFSPRING` (`{"speciesCodes": [...]}`) com `offspring_alive = 0` → `EMPTY`; ou mais de `lactation_max_days` dias desde o parto → `EMPTY`. Crias não informadas (`offspring_alive` nulo) não descartam a lactação. As janelas vêm da referência de gestação ATIVA da espécie/raça do animal, não da gravada no evento.
Partos previstos = animais `BRED` ou `PREGNANT` com `expected_birth_date` do evento que define o estado.
Índices: `(animal_id, event_at DESC)`, `(address_id, expected_birth_date)`, `(previous_version_id)`, `(server_seq)`.

### 3.8 nutrition (`080-nutrition.sql`)

**`feeding_plan`** · `STD` (cabeçalho lógico; mutável só nos campos de fluxo)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `animal_id` | `UUID` | não | FK (MVP: por animal; "lote" não existe como entidade) |
| `address_id` | `UUID` | não | FK |
| `status` | `VARCHAR(10)` | não | `ACTIVE`,`ENDED`; derivado das versões |
| `current_version_id` | `UUID` | sim | FK `feeding_plan_version`; atualizado ao criar versão |

**`feeding_plan_version`** · `STD` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `plan_id` | `UUID` | não | FK |
| `version_number` | `INTEGER` | não | `UNIQUE (plan_id, version_number)` |
| `valid_from` | `DATE` | não | |
| `valid_to` | `DATE` | sim | nulo = sem fim; a versão seguinte encerra a anterior no dia anterior ao seu `valid_from` (calculado, não sobrescrito) |
| `goal` | `VARCHAR(20)` | não | `MAINTENANCE`,`WEIGHT_GAIN`,`WEIGHT_LOSS`,`RECOVERY`,`GROWTH`,`GESTATION_LACTATION`,`OTHER` |
| `instructions` | `TEXT` | sim | orientações |
| `prescribed_by` | `UUID` | não | FK `app_user` (VET) |
| `prescribed_at` | `TIMESTAMPTZ` | não | `event_at` da prescrição |
| `recorded_at` | `TIMESTAMPTZ` | não | |
| `recorded_offline` | `BOOLEAN` | não | |
| `change_reason` | `VARCHAR(500)` | sim | obrigatório a partir da versão 2 |

**`feeding_plan_item`** · `STD` · append-only (pertence à versão)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `plan_version_id` | `UUID` | não | FK |
| `food_id` | `UUID` | não | FK `food` |
| `quantity` | `NUMERIC(10,3)` | não | por ocorrência |
| `unit` | `VARCHAR(10)` | não | `g`,`kg`,`mL` |
| `schedule_times` | `TIME[]` | não | horários locais (fuso `America/Sao_Paulo`); `frequency_per_day = cardinality` |
| `notes` | `VARCHAR(500)` | sim | |

**`feeding_execution`** · `STD`, `CLIN` · append-only
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `plan_item_id` | `UUID` | não | FK `feeding_plan_item` |
| `plan_version_id` | `UUID` | não | FK (desnormalizado) |
| `animal_id` | `UUID` | não | FK |
| `address_id` | `UUID` | não | FK |
| `scheduled_at` | `TIMESTAMPTZ` | não | ocorrência prevista (data + horário do item) |
| `status` | `VARCHAR(10)` | não | `DONE`,`PARTIAL`,`NOT_DONE` |
| `actual_quantity` | `NUMERIC(10,3)` | sim | obrigatório em `PARTIAL` |
| `not_done_reason` | `VARCHAR(300)` | sim | obrigatório em `NOT_DONE` |

Ocorrências previstas não são materializadas (ADR-011): calculadas de `valid_from..valid_to × schedule_times`.
Idempotência offline: `UNIQUE (plan_item_id, scheduled_at) WHERE previous_version_id IS NULL`. Segunda marcação da mesma ocorrência por outro aparelho = `DUPLICATE` se idêntica, senão é gravada como correção divergente (§5.2).
Índices: `(animal_id, scheduled_at DESC)`, `(address_id, scheduled_at)`, `(previous_version_id)`, `(server_seq)`.

### 3.9 environment (`090-environment.sql`)

**`environment_assessment`** · `STD`, `CLIN` · append-only (por endereço, não por animal)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `address_id` | `UUID` | não | FK |
| `overall_note` | `TEXT` | sim | |
| `index_score` | `NUMERIC(5,1)` | sim | 0–100: `100 × Σpontos ÷ (2 × itens avaliados sem NOT_APPLICABLE)`; nulo se itens avaliados < `minimumItemsForIndex` (`clinical_setting`) |
| `index_band` | `VARCHAR(30)` | sim | rótulo da faixa ("Bom", "Regular", "Crítico") |

**`environment_assessment_item`** · `STD` · append-only (gravado junto com o cabeçalho; correção gera novo cabeçalho com todos os itens)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `assessment_id` | `UUID` | não | FK |
| `checklist_item_id` | `UUID` | não | FK `environment_checklist_item` |
| `rating` | `VARCHAR(20)` | não | `ADEQUATE`,`PARTIAL`,`INADEQUATE`,`NOT_APPLICABLE` |
| `note` | `VARCHAR(500)` | sim | |

`UNIQUE (assessment_id, checklist_item_id)`. Índice `(address_id, event_at DESC)` no cabeçalho.

### 3.10 alerts (`100-alerts.sql`)

**`alert`** · `STD` · append-only exceto colunas de fluxo (estado e desfecho)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `rule_id` | `UUID` | não | FK `alert_rule` (linha versionada) |
| `rule_code` | `VARCHAR(60)` | não | cópia (consulta e exibição) |
| `rule_version` | `INTEGER` | não | cópia |
| `type` | `VARCHAR(10)` | não | `RANGE`,`TREND`,`SCHEDULE` |
| `severity` | `VARCHAR(10)` | não | severidade **efetiva** no disparo (após rebaixamento por contexto) |
| `downgraded` | `BOOLEAN` | não | `DEFAULT false`; `true` quando rebaixada por `context` |
| `state` | `VARCHAR(12)` | não | `OPEN`,`ACKNOWLEDGED`,`RESOLVED`,`DISMISSED` |
| `animal_id` | `UUID` | sim | FK; nulo só em alertas de ambiente (`CHECK (animal_id IS NOT NULL OR environment_assessment_id IS NOT NULL)`) |
| `address_id` | `UUID` | não | FK (escopo) |
| `encounter_id` | `UUID` | sim | FK (regras `COMPOSITE` de atendimento) |
| `environment_assessment_id` | `UUID` | sim | FK (AMB-IDX-01, AMB-CRIT-01) |
| `measurement_id` | `UUID` | sim | FK (alertas `RANGE`/`TREND` de aferição) |
| `vaccination_id` | `UUID` | sim | FK (agenda de vacina) |
| `reproductive_event_id` | `UUID` | sim | FK (parto previsto) |
| `feeding_plan_item_id` | `UUID` | sim | FK (execução pendente) |
| `measurement_type` | `VARCHAR(30)` | sim | |
| `observed_value` | `NUMERIC(10,3)` | sim | 39,8 |
| `unit` | `VARCHAR(10)` | sim | |
| `context` | `JSONB` | não | `DEFAULT '{}'`; ex.: `{"lossPercent":8,"windowDays":14}`, `{"dueDate":"2026-10-18","daysUntil":12}`, `{"scheduledAt":"…"}`, `{"measurementContext":"POST_EXERCISE"}` |
| `summary` | `VARCHAR(300)` | não | pt-BR renderizado no disparo ("temperatura 39,8 °C") |
| `dedup_key` | `VARCHAR(200)` | não | ver abaixo |
| `triggered_at` | `TIMESTAMPTZ` | não | |
| `acknowledged_at` / `acknowledged_by` | `TIMESTAMPTZ` / `UUID` | sim | |
| `resolved_at` / `resolved_by` | `TIMESTAMPTZ` / `UUID` | sim | |
| `resolution_note` | `VARCHAR(1000)` | sim | |
| `dismissed_at` / `dismissed_by` | `TIMESTAMPTZ` / `UUID` | sim | |
| `dismiss_reason_id` | `UUID` | sim | FK `dismiss_reason`; obrigatório em `DISMISSED` (`CHECK`) |
| `dismiss_note` | `VARCHAR(1000)` | sim | |

`dedup_key` (ADR-014): `RANGE` = `R:<ruleCode>:M:<measurementId>` (`COMPOSITE`: `R:<ruleCode>:E:<encounterId>`; ambiente: `R:<ruleCode>:EA:<assessmentId>`); `TREND` = `T:<ruleCode>:A:<animalId>`; `SCHEDULE` = `S:<ruleCode>:<subjectId>[:<scheduledAt>]`. Índice `UNIQUE (dedup_key) WHERE state IN ('OPEN','ACKNOWLEDGED')` (jobs e reprocessamentos não duplicam alerta ativo).
Transições: `OPEN→ACKNOWLEDGED`, `OPEN|ACKNOWLEDGED→RESOLVED`, `OPEN|ACKNOWLEDGED→DISMISSED`. Estados finais não mudam. Cada transição grava `audit_log`.
Correção da aferição de origem: alertas `RANGE` ativos da versão anterior são resolvidos automaticamente pelo sistema (`resolved_by` nulo, `resolution_note='Aferição corrigida'`) e a nova versão é reavaliada.
Índices: `(address_id, state, severity, triggered_at DESC)`, `(animal_id, state)`, `(measurement_id)`, `(server_seq)`.

### 3.11 sync (`110-sync.sql`)

**`sync_operation`** (log de idempotência; sem `STD`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `UUID` | não | PK |
| `user_id` | `UUID` | não | FK |
| `idempotency_key` | `UUID` | não | `UNIQUE (user_id, idempotency_key)` |
| `device_id` | `VARCHAR(64)` | não | |
| `source_device` | `VARCHAR(20)` | não | |
| `entity` | `VARCHAR(40)` | não | enum de entidades do sync (`contratos-api.md` §9) |
| `entity_id` | `UUID` | não | |
| `op` | `VARCHAR(10)` | não | `UPSERT`,`DELETE` |
| `status` | `VARCHAR(10)` | não | `APPLIED`,`CONFLICT`,`REJECTED` (o `DUPLICATE` é a resposta a uma chave já existente, não é gravado) |
| `request_hash` | `CHAR(64)` | não | SHA-256 do payload; mesma chave com hash diferente → `REJECTED` (`idempotency-key-reuse`) |
| `response` | `JSONB` | não | resultado devolvido (reenviado em `DUPLICATE`) |
| `received_at` | `TIMESTAMPTZ` | não | |

Índices: `(user_id, received_at DESC)`, `(entity, entity_id)`. Retenção: 30 dias (excede os 7 dias offline + 8 de refresh).

**`sync_conflict`** · `STD`
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `kind` | `VARCHAR(25)` | não | `FIELD`,`EDIT_AFTER_DELETE`,`DIVERGENT_CORRECTION` |
| `entity` | `VARCHAR(40)` | não | |
| `entity_id` | `UUID` | não | registro de cadastro, ou versão-base corrigida em `DIVERGENT_CORRECTION` |
| `field` | `VARCHAR(60)` | sim | camelCase; obrigatório em `FIELD` |
| `server_value` | `JSONB` | sim | valor vigente no momento do conflito |
| `client_value` | `JSONB` | sim | valor rejeitado |
| `base_version` | `BIGINT` | sim | versão conhecida pelo cliente |
| `server_field_version` | `BIGINT` | sim | |
| `competing_record_ids` | `UUID[]` | sim | versões concorrentes em `DIVERGENT_CORRECTION` |
| `address_id` | `UUID` | sim | escopo (nulo para `company`) |
| `client_user_id` | `UUID` | não | FK `app_user`, autor da escrita rejeitada |
| `server_user_id` | `UUID` | sim | autor do valor vigente |
| `sync_operation_id` | `UUID` | sim | FK |
| `state` | `VARCHAR(10)` | não | `OPEN`,`RESOLVED` |
| `resolution` | `VARCHAR(15)` | sim | `KEEP_SERVER`,`USE_CLIENT`,`CUSTOM`,`CHOOSE_VERSION` |
| `resolved_value` | `JSONB` | sim | valor final (ou id da versão escolhida) |
| `resolved_by` | `UUID` | sim | |
| `resolved_at` | `TIMESTAMPTZ` | sim | |

Índices: `(state, address_id)`, `(client_user_id, state)`, `(entity, entity_id)`.
Visibilidade: `ADMIN` todos; `VET` os próprios (`client_user_id` ou `server_user_id` = ele), §4.1.

### 3.12 audit (`120-audit.sql`)

**`audit_log`** · append-only absoluto (sem `STD`; `REVOKE UPDATE, DELETE` do usuário da aplicação)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `BIGSERIAL` | não | PK |
| `occurred_at` | `TIMESTAMPTZ` | não | |
| `actor_user_id` | `UUID` | sim | nulo = sistema |
| `actor_profile` | `VARCHAR(10)` | sim | |
| `source_device` | `VARCHAR(20)` | não | |
| `device_id` | `VARCHAR(64)` | sim | |
| `correlation_id` | `VARCHAR(64)` | sim | `X-Correlation-Id` |
| `action` | `VARCHAR(20)` | não | `CREATE`,`UPDATE`,`DELETE`,`CORRECT`,`STATE_CHANGE`,`LOGIN`,`LOGIN_FAILED`,`LOGOUT`,`PASSWORD_RESET`,`CONFLICT_RESOLVE`,`EXPORT`,`ANONYMIZE`,`VALIDATE` |
| `entity` | `VARCHAR(40)` | sim | nome da tabela |
| `entity_id` | `UUID` | sim | |
| `address_id` | `UUID` | sim | para filtro |
| `changes` | `JSONB` | sim | `{campo:{old,new}}`; campos PII de `tutor` e e-mail/nome de `app_user` gravam só `{"changed":true}` (sem valores) |
| `metadata` | `JSONB` | sim | ex.: `{dismissReason:"…", note:"…"}` no descarte de alerta |

Índices: `(entity, entity_id, occurred_at DESC)`, `(actor_user_id, occurred_at DESC)`, `(occurred_at DESC)`, `(action)`.

### 3.13 dataexport (`130-export.sql`)

**`data_export_run`** (RF-B09; sem `STD`)
| Coluna | Tipo | N | Notas |
|---|---|---|---|
| `id` | `UUID` | não | PK |
| `trigger` | `VARCHAR(10)` | não | `SCHEDULED` (semanal, §10.2),`MANUAL` |
| `triggered_by` | `UUID` | sim | FK `app_user` (ADMIN) |
| `status` | `VARCHAR(10)` | não | `RUNNING`,`SUCCEEDED`,`FAILED` |
| `from_server_seq` | `BIGINT` | não | exclusivo; = `to_server_seq` da última execução `SUCCEEDED` |
| `to_server_seq` | `BIGINT` | sim | inclusivo; marca d'água segura no início (§2.1) |
| `started_at` | `TIMESTAMPTZ` | não | |
| `finished_at` | `TIMESTAMPTZ` | sim | |
| `row_counts` | `JSONB` | sim | `{"animal":12,"measurement":340,…}` |
| `files` | `JSONB` | sim | `[{"entity":"measurement","path":"exports/2026-W40/measurement.parquet","rows":340,"sha256":"…"}]` |
| `error_message` | `VARCHAR(2000)` | sim | sem PII |

`UNIQUE INDEX (status) WHERE status='RUNNING'` (uma execução por vez). Pseudonimização na geração: ids de tutor e usuário → HMAC-SHA256 com salt `PETLIVES_EXPORT_SALT`; sem nome/telefone/e-mail; sem CEP; coordenadas com 2 casas (skill LGPD).

---

## 4. Visão de linha do tempo

`animal_timeline_v` (criada em `120-audit.sql`, depois de todas as tabelas clínicas; ADR-010): `UNION ALL` das versões **vigentes** de

| `kind` | Origem | `record_id` | `event_at` |
|---|---|---|---|
| `ENCOUNTER` | `encounter` (agrupa suas aferições e anamnese) | `encounter.id` | `started_at` |
| `VACCINATION` | `vaccination` | id | `event_at` |
| `REPRODUCTIVE_EVENT` | `reproductive_event` | id | `event_at` |
| `FEEDING_EXECUTION` | `feeding_execution` | id | `event_at` |
| `FEEDING_PLAN_VERSION` | `feeding_plan_version` | id | `prescribed_at` |
| `COAT_CHANGE` | `coat_history` | id | `changed_at` |

Colunas: `animal_id, kind, record_id, event_at, recorded_at, author_id, source_device, recorded_offline, address_id`. Paginação por chave `(event_at DESC, record_id DESC)`. Os detalhes de cada `kind` (incluindo as versões anteriores de registros corrigidos) são carregados em lote pelo serviço.

---

## 5. Append-only

| Tabela | Regra |
|---|---|
| `measurement`, `anamnesis`, `vaccination`, `reproductive_event`, `feeding_execution`, `environment_assessment` | sem UPDATE de conteúdo; só colunas derivadas `divergent_correction`, `rejected_by_conflict_id` (e `server_seq`/`version` pelo gatilho). Correção = nova linha. Sem DELETE nem `deleted_at`. |
| `environment_assessment_item`, `feeding_plan_version`, `feeding_plan_item`, `coat_history` | sem UPDATE nem DELETE. |
| `alert` | só colunas de fluxo: `state`, `acknowledged_*`, `resolved_*`, `resolution_note`, `dismissed_*`, `dismiss_reason_id`, `dismiss_note`. Nunca excluído. |
| `encounter` | `reason`/`notes` editáveis enquanto `OPEN`; depois só leitura. |
| `feeding_plan` | só `status` e `current_version_id`. |
| `audit_log`, `login_attempt`, `sync_operation` | inserção apenas (`REVOKE UPDATE, DELETE`); expurgo por job com retenção documentada (exceto `audit_log`, sem expurgo). |

Garantia no banco: gatilho `forbid_clinical_update()` (em `050-clinical.sql`, aplicado às tabelas clínicas) rejeita UPDATE que altere coluna fora da lista permitida e qualquer DELETE.

---

## 6. Plano de changelogs Liquibase

Pasta `backend/src/main/resources/db/changelog/`. Master `db.changelog-master.yaml` (dono: orquestrador) com **includes explícitos** na ordem abaixo (não `includeAll`, para evitar inclusão acidental). Cada arquivo começa com `--liquibase formatted sql`; changesets `--changeset petlives:<arquivo>-<n>`; nunca editar arquivo já commitado: alterações futuras entram como novo arquivo na faixa do módulo (ex.: `011-identity-add-x.sql`).

| Arquivo | Conteúdo | Faixa livre do módulo |
|---|---|---|
| `changes/001-shared.sql` | extensões `pg_trgm`; sequência `global_server_seq`; funções `set_sync_columns()` | 002–009 |
| `changes/010-identity.sql` | `app_user` (sem FK `tutor_id` ainda), `user_company_link`, `user_address_link` (FKs para empresa/endereço adicionadas em 020), `refresh_token`, `password_reset_token`, `login_attempt` | 011–019 (015 = limite de taxa: índices de `login_attempt` e `forgot_password_request`) |
| `changes/020-organization.sql` | `company`, `address`; FKs dos vínculos | 021–029 |
| `changes/030-registry.sql` | `tutor`, `animal` (sem FKs para catálogo e `birth_event_id`), `animal_identifier`, `coat_history`, `animal_breed_origin`; FK `app_user.tutor_id` | 031–039 |
| `changes/040-catalog.sql` | `catalog_version` (linha 1), `clinical_setting`, todos os catálogos (incl. `weight_formula`), `catalog_suggestion`, gatilho `bump_catalog_version()`; FKs de `animal`, `coat_history`, `animal_breed_origin` para catálogos | 041–049 |
| `changes/050-clinical.sql` | `encounter`, `measurement`, `anamnesis`; função `forbid_clinical_update()` | 051–059 |
| `changes/060-health.sql` | `vaccination` | 061–069 |
| `changes/070-reproduction.sql` | `reproductive_event`; FK `animal.birth_event_id` | 071–079 |
| `changes/080-nutrition.sql` | `feeding_plan`, `feeding_plan_version`, `feeding_plan_item`, `feeding_execution` | 081–089 |
| `changes/090-environment.sql` | `environment_assessment`, `environment_assessment_item` | 091–099 |
| `changes/100-alerts.sql` | `alert` | 101–109 |
| `changes/110-sync.sql` | `sync_operation`, `sync_conflict`; FKs `*.rejected_by_conflict_id` | 111–119 |
| `changes/120-audit.sql` | `audit_log` + `REVOKE`; visão `animal_timeline_v` | 121–129 |
| `changes/130-export.sql` | `data_export_run` | 131–139 |
| `changes/900-seed-catalog.sql` | catálogos gerados de `docs/semente-clinica.json` v0.1.0 (todas as linhas `validated=false`, `source` da semente; códigos gerados conforme §3.4); `INSERT … ON CONFLICT DO NOTHING`; FKs por subselect em `code`; grava `catalog_version.seed_version`. Nova versão da semente = novo arquivo `901-…` | 901–909 |
| `changes/910-seed-demo.sql` | dados de demonstração, `context:dev` (não roda em produção) | 911–919 |

Gatilhos `set_sync_columns` são criados no mesmo arquivo de cada tabela (`CREATE TRIGGER … BEFORE INSERT OR UPDATE … EXECUTE FUNCTION set_sync_columns()`).

### 6.1 Seed de demonstração (`910-seed-demo.sql`, `context:dev`)
Todas as datas são **relativas** a `now()`/`current_date` (ex.: `current_date - 18`), para que o painel "Hoje" reproduza as telas em qualquer dia. UUIDs fixos literais para facilitar testes. Senha de todos os usuários demo: hash BCrypt literal no arquivo (gerado uma vez); a senha em claro fica só em `.env.example` (`PETLIVES_DEMO_PASSWORD`), nunca no changelog.

| Grupo | Dados |
|---|---|
| Usuários | 1 `ADMIN` (admin@petlives.local); 2 `VET`: Dra. Helena Bortolini (empresas 1 e 2; endereços A1, A2, A3), Dr. Marcos Lemos (empresa 1; A1, A2); 1 `OBSERVER` (aluno, empresa 1; A1, A2); 1 `TUTOR` Rafael Menegazzo (empresa 1; A1; `tutor_id` → tutor Rafael) |
| Empresas | E1 "Unisul · Clínica-escola"; E2 "Haras Boa Vista" (fictício) |
| Endereços | A1 "Clínica-escola Unisul, Pedra Branca" (`CLINIC`, E1); A2 "Setor de pequenos mamíferos e aves, Pedra Branca" (`LABORATORY`, E1); A3 "Haras Boa Vista, sede" (`STUD_FARM`, E2) |
| Tutores | Rafael Menegazzo (E1); 1 tutor da E2 |
| Animais (10) | Thor (cão, golden retriever, macho, nascido `current_date - 4 anos 6 meses`, A1, tutor Rafael, microchip 985112004771233, pelagem "Dourada; mancha branca no peito", pais externos); Pipoca (cão, pinscher miniatura, fêmea, A1); Luna (cão SRD, fêmea, A1); Mel (gata, fêmea, A1, coberta por Café); Café (gato, macho, A1); Nuvem (coelha, fêmea, A2, coberta por Pingo); Pingo (coelho, macho, A2); Bolinha (ave, calopsita, A2); Estrela (égua crioula, A3, coberta por Trovão); Trovão (garanhão, A3) |
| Aferições | Thor: ~12 pesos do filhote ao adulto dentro da faixa da raça; peso de `current_date - 18` corrigido (23,1 → 32,1 kg, autor Helena, correção Marcos, motivo "troca de dígitos; a balança indicava 32,1 kg"); atendimento de hoje 08:52 offline (Helena, `APP_ANDROID`): temperatura 39,8 °C `ABOVE`, FC 96, FR 24, peso 32,4, ECC 5. Estrela: FC 72 bpm. Pipoca: pesos com queda de 8% em 14 dias |
| Vacinas | Thor `V8_V10` reforço (`BOOSTER`, lote L2381, `current_date - 46`, próxima em 1 ano); Thor antirrábica (`RAIVA_CAO`) com `next_dose_due_date = current_date + 12` (dentro dos 15 dias de `vaccine_alert_lead_days` do cão); Luna V10 reforço vencido há 10 dias; Estrela `INFLUENZA_EQU` vencida há 18 dias |
| Reprodução | Nuvem: cobertura em `current_date - 24` (gestação 31 d); Estrela: cobertura em `current_date - 331` (340 d); Mel: cobertura em `current_date - 51` (65 d) |
| Plano alimentar | Thor: "Ração terapêutica (dieta coadjuvante)" 320 g às 07:30 e 12:00 (execução de 07:30 marcada pelo tutor via `TUTOR_PORTAL`); Mel: "Ração úmida (sachê/lata)" às 11:00 sem execução; execuções dos últimos 7 dias geradas com ~86% de aderência |
| Alertas | gerados pelas regras da semente (os códigos do desenho são ilustrativos): Estrela FC-EQU-02 `CRITICAL` `OPEN`; Thor TEMP-REF-01 `WARNING` `OPEN` (39,8 °C acima da faixa do cão adulto); Pipoca PESO-CAN-01 `WARNING` `ACKNOWLEDGED` (perda de 8%); Thor VAC-AGENDA-01 `INFO` `OPEN` (antirrábica); Estrela e Luna VAC-AGENDA-02 `WARNING` `OPEN` (vacinas vencidas); 1 `DISMISSED` e 1 `RESOLVED` para as abas |
| Conflitos | 3 `sync_conflict` `OPEN` do tipo `FIELD` (ex.: `animal.name` de Pipoca, `animal.birthDate` de Luna, `tutor.phone` de Rafael), autor do lado cliente = Marcos |
| Ambiente | 1 avaliação de A1 |

Os totais do desenho (248 animais, 37 atendimentos) não são reproduzidos; os casos nomeados sim. Os textos e códigos de regra do desenho (TEMP-CAN-01 "acima de 39,2 °C", PESO-VAR-03 "5% em 14 dias", VAC-AGENDA-07 "30 dias") divergem da semente; vale a semente.
