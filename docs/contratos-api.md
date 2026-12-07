# Contratos de API · PetLives

Fonte: `docs/requisitos.md` (§4, §5, §7.2, §7.3, §9.4, §9.5, §9.7), telas `docs/design/telas/*.png`, modelo em `docs/modelo-dados.md` (enums e colunas definidos lá; aqui usamos os mesmos valores em camelCase nos campos e `UPPER_SNAKE_CASE` nos enums).
Contrato antes do código: nenhuma rota fora desta lista (regra de ouro 11). O OpenAPI gerado pelo backend (RF-B11) deve bater com este documento.

---

## 1. Convenções

### 1.1 Prefixos e transporte
| Prefixo | Cliente | Perfis |
|---|---|---|
| `/api/mobile/v1` | app Flutter (fase 2) | `VET`, `OBSERVER` (só leitura), `TUTOR` (próprios animais) |
| `/api/web/v1` | portal Vue | `ADMIN`, `VET`, `OBSERVER`, `TUTOR` (conforme rota) |
| `/api/admin/v1` | portal Vue, área administrativa | só `ADMIN` |

- JSON UTF-8, campos em camelCase, `null` explícito para ausente em respostas.
- Datas/horas: ISO-8601 em UTC com `Z` (`2026-09-30T11:52:00Z`). Datas puras: `YYYY-MM-DD`. Horários de plano alimentar: `HH:mm` local. "Hoje", "semana" e "dia" são calculados no fuso `America/Sao_Paulo` (config `petlives.timezone`); semana = segunda a domingo.
- IDs: UUID (string). Em criações o cliente **pode** enviar `id` (UUID v7, ADR-005); repetir o mesmo `id` com o mesmo conteúdo devolve o recurso existente (200), com conteúdo diferente devolve 409 `id-already-used`.
- Autenticação: `Authorization: Bearer <accessToken>` em todas as rotas, exceto `login`, `refresh`, `forgot-password`, `reset-password`.
- `X-Correlation-Id`: aceito na requisição (gerado se ausente, UUID) e devolvido em toda resposta; vai para o log e para `audit_log.correlation_id`.
- Mobile envia também `X-Device-Id` (id da instalação) e `X-Device-Platform` (`ANDROID`|`IOS`), que definem `sourceDevice`.
- Unidades: SI apenas (ver `modelo-dados.md` §2.6). Valores numéricos como número JSON (ponto decimal).
- Atualizações parciais: `PATCH` com só os campos alterados + `baseVersion` (ADR-009). Exclusão: `DELETE` = exclusão lógica (`deletedAt`), 204.

### 1.2 Paginação (ADR-008)
Todas as listagens usam cursor opaco:
- Query: `cursor` (string opaca, ausente na 1ª página), `limit` (padrão 20, máx. 100), `q` (busca textual quando a rota declara), `sort` (valores aceitos declarados por rota).
- Resposta `Page<T>`:
```ts
Page<T> { items: T[]; nextCursor: string | null; totalCount: number }
```
`totalCount` é o total do filtro dentro do escopo (alimenta "Carregar anteriores (43)" = `totalCount − itens já carregados`). Exceção: `GET /api/mobile/v1/sync/pull` usa cursor numérico `server_seq` (§9.3).

### 1.3 Erros (RFC 7807)
`Content-Type: application/problem+json`.
```ts
Problem {
  type: string;          // "urn:petlives:problem:<slug>" (§10)
  title: string;         // pt-BR, curto
  status: number;
  detail: string | null; // pt-BR, sem dados pessoais
  instance: string;      // caminho da requisição
  correlationId: string;
  errors?: FieldError[];
}
FieldError {
  field: string;         // caminho camelCase ("numericValue", "items[0].quantity")
  code: string;          // "REQUIRED", "INVALID_FORMAT", "HARD_LIMIT", "OUT_OF_SCOPE", "UNIQUE", …
  message: string;       // pt-BR
  rejectedValue?: unknown;
  min?: number; max?: number; unit?: string;   // HARD_LIMIT
  suggestion?: number | null;                  // HARD_LIMIT: 398 → 39.8
}
```

### 1.4 Autorização (três camadas, §9.5)
1. **Perfil**: cada rota lista os perfis permitidos. Perfil não permitido → 403 `forbidden`.
2. **Escopo** (`petlives-domain`): `allowedAddresses(u)` = endereços de `user_address_link` cujo `company_id` ∈ `user_company_link` do usuário, ativos. `ADMIN` = todos.
3. **Recurso**: o `addressId` do recurso (ou do animal) deve estar em `allowedAddresses`; para `TUTOR`, também `animal.tutorId = user.tutorId`. Fora do escopo → **404** `not-found` (não revela existência).

Notação usada nas rotas:
- **S-ADDR**: filtro/validação por `address_id ∈ allowedAddresses`.
- **S-TUTOR**: S-ADDR + `animal.tutor_id = user.tutor_id` quando o perfil é `TUTOR`.
- **S-COMPANY**: `company_id ∈` empresas vinculadas.
- **S-WRITE**: em escritas, o endereço de destino (e o do animal) deve estar no escopo; senão 404.
- **S-TUTORREC** (registro `tutor`): visível se ao menos um animal ativo do tutor está em `allowedAddresses`; tutor sem nenhum animal é visível a VET/ADMIN das empresas vinculadas (para cadastrar e depois vincular). Busca `q` por nome de tutor segue a mesma regra.
- **Endereço de referência**: leituras ligadas a animal (ficha, linha do tempo, séries, listas clínicas por animal, alertas, agendas) usam o **endereço atual do animal**; `address_id` gravado nos registros clínicos é histórico (onde ocorreu) e só filtra relatórios (G1/G2) e a auditoria. Após transferência, o veterinário do endereço antigo deixa de ver o animal e seus registros.
- **G**: global (só `ADMIN`).

### 1.5 Regras de perfil transversais
- `ADMIN` não **cria** registro clínico (atendimento, aferição, anamnese, vacinação, evento reprodutivo, prescrição de plano, avaliação ambiental) → 403 `admin-cannot-record-clinical`. Pode **corrigir** registro clínico (§4.1) e marcar execução de plano (§4.5.12).
- Correção clínica: `VET` (autor ou outro veterinário) no escopo, ou `ADMIN` (ADR-016).
- `OBSERVER`: só leitura; nunca recebe dados pessoais do tutor (§2.2).
- `TUTOR`: cadastra animal (sem dado clínico), vê só os próprios animais, marca execução do plano alimentar, exporta os próprios dados.

---

## 2. Variantes de DTO por perfil

### 2.1 Referências comuns
```ts
AuthorRef { id: string | null; name: string | null; profile: "ADMIN"|"VET"|"OBSERVER"|"TUTOR" | null }
// Autoria em registros: author + eventAt + recordedAt + sourceDevice (+ recordedOffline)
Authorship { author: AuthorRef; eventAt: string; recordedAt: string; receivedAt: string; sourceDevice: SourceDevice; recordedOffline: boolean }
SourceDevice = "APP_ANDROID"|"APP_IOS"|"WEB_PORTAL"|"TUTOR_PORTAL"|"SYSTEM"
AnimalRef { id: string; name: string; speciesCode: string; speciesName: string }
AddressRef { id: string; name: string; companyId: string }
TutorRef { id: string; name: string; phone: string | null; email: string | null }
CodeLabel { code: string; label: string }
```
`receivedAt` = `created_at` do servidor.

### 2.2 Observador (RF-W17, regra de ouro 2)
O backend monta o DTO sem dados pessoais; não há campo oculto pelo frontend:
- Todo `tutor: TutorRef` vira `tutor: null` e o DTO traz `tutorRedacted: true`.
- `AuthorRef` cujo usuário tem perfil `TUTOR` vira `{ id: null, name: null, profile: "TUTOR" }` (o portal exibe "Tutor").
- Rotas de tutor (`/tutors/**`) e exportações → 403.
- Filtro `q` não pesquisa campos de tutor para observador.
- Sync pull para observador: entidade `tutor` não é enviada; `animal.tutorId` vai `null`.

### 2.3 Tutor (RF-W16)
- Escopo S-TUTOR em toda leitura de animal e dados clínicos.
- `AuthorRef` de veterinários é exibido normalmente.
- Sem acesso a alertas, painel, conflitos, auditoria, outros tutores.
- Relatório (§8.5) restrito aos próprios animais.

---

## 3. DTOs compartilhados

```ts
UserMe {
  id: string; name: string; email: string;
  profile: "ADMIN"|"VET"|"OBSERVER"|"TUTOR";
  tutorId: string | null;
  companies: { id: string; name: string }[];          // vínculos (ADMIN: [])
  addresses: AddressRef[];                              // vínculos (ADMIN: [])
  effectiveScope: { global: boolean; companyIds: string[]; addressIds: string[] };
  counters: { openSyncConflicts: number };              // selo "Sincronização 3" (ADMIN/VET; demais 0)
  displaySubtitle: string;                              // "Veterinária · Unisul" (pt-BR, perfil + 1ª empresa)
}

AnimalSummary {
  id: string; name: string;
  species: { id: string; code: string; name: string };
  breed: { id: string; name: string } | null; breedKind: "DEFINED"|"UNDEFINED"|"CROSSBREED";
  sex: "MALE"|"FEMALE"|"UNKNOWN";
  birthDate: string | null; birthDateEstimated: boolean; ageMonths: number | null;
  address: AddressRef;
  tutor: TutorRef | null; tutorRedacted: boolean;
  status: "ACTIVE"|"INACTIVE"|"DECEASED";
  activeAlerts: { critical: number; warning: number; info: number };
  validated: boolean;                                    // cadastro feito por tutor e já validado por VET
}

AnimalDetail extends AnimalSummary {
  version: number;
  coat: { color: CodeLabel | null; pattern: string | null; hairType: string | null; markingsDescription: string | null };
  identifiers: AnimalIdentifierDto[];
  breedOrigins: { id: string; name: string }[];
  mother: AnimalRef | null; father: AnimalRef | null;
  motherExternal: { name: string; registry: string | null } | null;
  fatherExternal: { name: string; registry: string | null } | null;
  reproductiveStatus: ReproductiveStatus | null;        // fêmeas
  completeness: { percent: number; missing: CodeLabel[] }; // de completeness_field
  validatedBy: AuthorRef | null; validatedAt: string | null;
  openConflicts: { field: string; conflictId: string }[]; // indicação visual §5.3
  createdAt: string; updatedAt: string;
}

AnimalIdentifierDto { id: string; type: "MICROCHIP"|"EAR_TAG"|"TATTOO"|"PEDIGREE_REGISTRY"|"SISBOV"|"NAME"|"OTHER"; value: string; appliedAt: string | null; status: "ACTIVE"|"LOST"|"REPLACED" }

MeasurementDto {
  id: string; encounterId: string; animalId: string;
  type: MeasurementType; numericValue: number | null; unit: string; method: string | null;
  details: object; note: string | null; context: MeasurementContext; ageGroup: AgeGroup;
  referenceStatus: "BELOW"|"WITHIN"|"ABOVE"|"NO_REFERENCE"|"NOT_COMPARABLE";
  reference: { min: number | null; max: number | null; unit: string; validated: boolean; rangeCode: string | null; basis: "REFERENCE_RANGE"|"BREED_WEIGHT"|"BCS_SCALE" } | null;
  authorship: Authorship;
  previousVersionId: string | null; correctionReason: string | null;
  divergentCorrection: boolean;
  corrected: boolean;                       // existe versão posterior
}
MeasurementType = "TEMPERATURE"|"HEART_RATE"|"RESPIRATORY_RATE"|"BLOOD_PRESSURE"|"CRT"|"WEIGHT"|"BCS"|"HYDRATION"|"BODY_MEASUREMENT"
MeasurementContext = "REST"|"POST_EXERCISE"|"RESTRAINT_STRESS"|"HOT_ENVIRONMENT"|"POST_TRANSPORT"
AgeGroup = "NEONATE"|"YOUNG"|"ADULT"
Severity = "INFO"|"WARNING"|"CRITICAL"
Profile = "ADMIN"|"VET"|"OBSERVER"|"TUTOR"
IdentifierType = "MICROCHIP"|"EAR_TAG"|"TATTOO"|"PEDIGREE_REGISTRY"|"SISBOV"|"NAME"|"OTHER"
ReproductiveEventType = "HEAT"|"NATURAL_MATING"|"ARTIFICIAL_INSEMINATION"|"PREGNANCY_DIAGNOSIS"|"BIRTH"|"ABORTION"|"WEANING"
FeedingGoal = "MAINTENANCE"|"WEIGHT_GAIN"|"WEIGHT_LOSS"|"RECOVERY"|"GROWTH"|"GESTATION_LACTATION"|"OTHER"
TimelineKind = "ENCOUNTER"|"VACCINATION"|"REPRODUCTIVE_EVENT"|"FEEDING_EXECUTION"|"FEEDING_PLAN_VERSION"|"COAT_CHANGE"

AlertDto {
  id: string; ruleCode: string; ruleVersion: number; ruleDescription: string; ruleValidated: boolean;
  type: "RANGE"|"TREND"|"SCHEDULE"; severity: "INFO"|"WARNING"|"CRITICAL";
  state: "OPEN"|"ACKNOWLEDGED"|"RESOLVED"|"DISMISSED";
  animal: AnimalRef | null;               // null só em alertas de ambiente
  address: AddressRef; environmentAssessmentId: string | null; encounterId: string | null;
  downgraded: boolean;                    // severidade rebaixada pelo contexto da aferição
  summary: string;                          // "temperatura 39,8 °C", "perda de peso de 8% em 14 dias"
  measurementId: string | null; measurementType: MeasurementType | null;
  observedValue: number | null; unit: string | null; context: object;
  triggeredAt: string;
  acknowledged: { by: AuthorRef; at: string } | null;
  resolved: { by: AuthorRef | null; at: string; note: string | null } | null;
  dismissed: { by: AuthorRef; at: string; reason: CodeLabel; note: string | null } | null;
  version: number;
}
```

---
## 4. Autenticação (RF-W01, RF-M01, RF-B02, ADR-006)

As rotas abaixo existem com o mesmo contrato em `/api/web/v1` e em `/api/mobile/v1` (mesmo controlador; ADR-017). `{p}` = prefixo.

| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| A1 | `POST {p}/auth/login` | público | — |
| A2 | `POST {p}/auth/refresh` | público (refresh token) | — |
| A3 | `POST {p}/auth/logout` | autenticado | — |
| A4 | `POST {p}/auth/forgot-password` | público | — |
| A5 | `POST {p}/auth/reset-password` | público | — |
| A6 | `GET {p}/me` | autenticado | próprio |

**A1 login**
```ts
LoginRequest { email: string; password: string; deviceId?: string }
TokenResponse { accessToken: string; accessTokenExpiresAt: string; refreshToken: string; refreshTokenExpiresAt: string; user: UserMe }
```
- 200 `TokenResponse`. Acesso 24 h (JWT; claims `sub`, `profile`, `pwdAt`, `sid` = família do refresh; família revogada derruba o token de acesso, ADR-021), refresh 8 dias (opaco, guardado como hash).
- 401 `invalid-credentials` (mensagem única para e-mail inexistente ou senha errada). 423 `account-locked` com `lockedUntil` após 5 falhas em sequência (15 min); e-mail sem conta segue a mesma regra e devolve o mesmo `account-locked`, para não revelar quem existe. 429 `too-many-requests` (cabeçalho `Retry-After`, extra `retryAfterSeconds`) após 20 falhas do mesmo IP em 15 min. 403 `account-inactive`.
- Grava `login_attempt` e `audit_log` (`LOGIN`/`LOGIN_FAILED`).

**A2 refresh** (rotação)
```ts
RefreshRequest { refreshToken: string }
```
200 `TokenResponse` com **novo** refresh; o anterior é revogado (`replaced_by_id`). Reuso de refresh já revogado → revoga toda a família e 401 `refresh-token-reused`. Expirado/desconhecido → 401 `invalid-refresh-token`.

**A3 logout**: `LogoutRequest { refreshToken: string }` → 204; revoga a família (o token de acesso dessa sessão passa a dar 401 `unauthorized`). (O bloqueio de logout com pendências é regra do app, §5.4.)

**A4 forgot-password**: `{ email: string }` → 202 (não revela se existe; o e-mail sai de forma assíncrona). Envia e-mail SMTP com link `…/redefinir-senha?token=` válido por 1 h. 429 `too-many-requests` após 10 pedidos do mesmo IP em 1 h; acima de 3 pedidos por e-mail em 1 h o pedido responde 202 e não envia.

**A5 reset-password**: `{ token: string; newPassword: string }` → 204. Política: mínimo 10 caracteres, letras e números. 400 `validation-error`; 410 `reset-token-expired`. Revoga todos os refresh tokens e atualiza `password_changed_at`.

**A6 me**: 200 `UserMe`.

---

## 5. Administração (`/api/admin/v1`, só `ADMIN`, escopo G)

### 5.1 Usuários e vínculos (RF-W02)
| # | Método e rota | Notas |
|---|---|---|
| U1 | `GET /users` | `q` (nome, e-mail), `profile`, `status`, `companyId`; `sort=name|-createdAt` |
| U2 | `GET /users/{id}` | |
| U3 | `POST /users` | cria e envia e-mail de definição de senha (mesmo fluxo de A4) |
| U4 | `PATCH /users/{id}` | |
| U5 | `DELETE /users/{id}` | exclusão lógica + `status=INACTIVE` + revoga tokens; 422 `cannot-delete-self` |
| U6 | `PUT /users/{id}/links` | substitui o conjunto de vínculos |

```ts
UserDto { id: string; name: string; email: string; profile: Profile; status: "ACTIVE"|"INACTIVE"; tutorId: string | null;
          companies: { id: string; name: string }[]; addresses: AddressRef[]; lockedUntil: string | null; lastLoginAt: string | null; version: number }
UserCreateRequest { id?: string; name: string; email: string; profile: Profile; tutorId?: string; companyIds: string[]; addressIds: string[] }
UserPatchRequest  { baseVersion: number; name?: string; email?: string; status?: "ACTIVE"|"INACTIVE"; tutorId?: string | null }
UserLinksRequest  { companyIds: string[]; addressIds: string[] }
```
Validação (422 `invalid-links`): `ADMIN` sem vínculos; `VET` ≥1 empresa e ≥1 endereço; `OBSERVER`/`TUTOR` exatamente 1 empresa e ≥1 endereço; todo endereço pertence a uma empresa informada; `TUTOR` exige `tutorId` da mesma empresa. Perfil não muda após criação (422 `profile-immutable`; um perfil por usuário). 409 `email-already-used`.

### 5.2 Empresas e endereços (RF-W03)
| # | Método e rota | Notas |
|---|---|---|
| C1 | `GET /companies` | `q` (razão social, fantasia, documento), `status` |
| C2 | `GET /companies/{id}` | inclui `addresses: AddressDto[]` |
| C3 | `POST /companies` | |
| C4 | `PATCH /companies/{id}` | LWW por campo (§1.1) |
| C5 | `DELETE /companies/{id}` | 422 `company-has-active-addresses` |
| D1 | `GET /addresses` | `companyId`, `q`, `type`, `status` |
| D2 | `GET /addresses/{id}` | |
| D3 | `POST /addresses` | |
| D4 | `PATCH /addresses/{id}` | |
| D5 | `DELETE /addresses/{id}` | 422 `address-has-active-animals` |

```ts
CompanyDto { id: string; legalName: string; tradeName: string | null; documentType: "CNPJ"|"CPF"|"OTHER" | null; documentNumber: string | null;
             contactEmail: string | null; contactPhone: string | null; status: "ACTIVE"|"INACTIVE"; version: number; addresses?: AddressDto[] }
CompanyCreateRequest = Omit<CompanyDto, "id"|"version"|"addresses"> & { id?: string }
CompanyPatchRequest  = Partial<CompanyCreateRequest> & { baseVersion: number }
AddressDto { id: string; companyId: string; name: string; type: "FARM"|"PRODUCTION_UNIT"|"LABORATORY"|"CLINIC"|"STUD_FARM"|"OTHER";
             street: string | null; number: string | null; complement: string | null; district: string | null; city: string; state: string;
             country: string; postalCode: string | null; latitude: number | null; longitude: number | null; status: "ACTIVE"|"INACTIVE"; version: number }
AddressCreateRequest = Omit<AddressDto, "id"|"version"> & { id?: string }
AddressPatchRequest  = Partial<AddressCreateRequest> & { baseVersion: number }   // companyId não muda
```
Validação: CEP `^\d{5}-?\d{3}$` quando `country='BR'`; latitude −90..90, longitude −180..180; UF válida. 409 `document-already-used`.
Conflito de edição concorrente no portal (online): 409 `field-conflict` com `errors[]` (`code: "FIELD_CONFLICT"`, `rejectedValue` = valor atual do servidor); nada é aplicado e o usuário reenvia (ADR-009).

### 5.3 Catálogos (RF-W04)
`{catalog}` ∈ `species`, `breeds`, `coat-colors`, `vaccines`, `foods`, `reference-ranges`, `hard-limits`, `alert-rules`. Os demais catálogos da semente (`bcs_scale`, `gestation_reference`, `body_measurement_type`, `weight_formula`, `breed_predisposition`, `anamnesis_template`, `environment_checklist_item`, `dismiss_reason`, `hydration_reference`, `completeness_field`, `clinical_setting`) são só leitura via `GET /catalogs` (§6.2) e mudam por changelog novo gerado de nova versão da semente.

| # | Método e rota | Notas |
|---|---|---|
| K1 | `GET /catalogs/{catalog}` | `q`, `speciesId`, `active`, `validated`; inclui versões retiradas com `includeRetired=true` |
| K2 | `GET /catalogs/{catalog}/{id}` | |
| K3 | `POST /catalogs/{catalog}` | `validated=false` sempre na criação |
| K4 | `PATCH /catalogs/{catalog}/{id}` | catálogos versionados (`reference-ranges`, `hard-limits`, `alert-rules`): cria nova linha `ruleVersion+1`, retira a anterior, devolve a nova (201); demais: altera no lugar (200) |
| K5 | `DELETE /catalogs/{catalog}/{id}` | `active=false` (+`retiredAt`); nunca apaga |
| K6 | `POST /catalogs/{catalog}/{id}/validate` | marca `validated=true`, `validatedBy`, `validatedAt` (registro da validação da equipe veterinária) |

DTOs (todos com `id`, `code`, `active`, `version`; versionados também `ruleVersion`, `retiredAt`, `validated`, `validatedBy: AuthorRef | null`, `validatedAt`, `source`):
```ts
SpeciesDto        { name: string; namePlural: string | null; scientificName: string | null; bcsScaleCode: string | null; neonateMaxDays: number | null; youngMaxDays: number | null;
                    usesSizeClass: boolean; sizeClassRule: object | null; vaccineAlertLeadDays: number | null; bpAlertsEnabled: boolean; displayOrder: number; validated: boolean; source: string }
BreedDto          { speciesId: string; name: string; brachycephalic: boolean; adultWeightMinKg: number | null; adultWeightMaxKg: number | null; validated: boolean; source: string }
CoatColorDto      { speciesId: string; name: string }
VaccineDto        { name: string; speciesId: string; core: boolean; generatesSchedule: boolean; boosterIntervalDays: number | null;
                    withdrawalNote: string | null; notes: string | null; validated: boolean; source: string;
                    doses: { id: string; code: string; doseNumber: number; label: string; ageWeeks: number | null; intervalDaysFromPrevious: number | null }[] }
FoodDto           { name: string; category: string | null; defaultUnit: "g"|"kg"|"mL"; speciesId: string | null }
ReferenceRangeDto { speciesId: string; ageGroup: AgeGroup; sizeClass: "SMALL"|"MEDIUM"|"LARGE" | null; temperatureRoute: "RECTAL"|"CLOACAL" | null;
                    quantity: Quantity; minValue: number | null; maxValue: number | null; unit: string }
HardLimitDto      { speciesId: string | null; quantity: Quantity; minValue: number | null; minExclusive: boolean; maxValue: number | null; unit: string; suggestionDivisors: number[] }
AlertRuleDto      { name: string; type: "RANGE"|"TREND"|"SCHEDULE"; severity: Severity; speciesId: string | null; quantity: Quantity | null; params: object; description: string }
Quantity = "TEMPERATURE"|"HEART_RATE"|"RESPIRATORY_RATE"|"RESPIRATORY_PATTERN"|"SYSTOLIC_BP"|"DIASTOLIC_BP"|"MEAN_BP"|"CRT"|"WEIGHT"|"BCS"
         |"HYDRATION_PERCENT"|"BODY_MEASUREMENT"|"AMBIENT_TEMPERATURE"|"ENVIRONMENT_INDEX"|"ENVIRONMENT_ITEM"
```
Requests de criação = DTO sem campos de servidor (+ `id?`); `PATCH` = parcial + `baseVersion`. Vacina: `doses` é substituído inteiro no PATCH.
Validação: `params` com o vocabulário de `modelo-dados.md` §3.4 (`alert_rule`; chave desconhecida → 400); `minValue ≤ maxValue`; `unit` = SI da grandeza; `code` único (409 `code-already-used`).

### 5.4 Sugestões de catálogo (veterinário "sugere", §4.1)
| # | Método e rota | Notas |
|---|---|---|
| K7 | `GET /catalog-suggestions` | `status` (padrão `PENDING`), `catalog` |
| K8 | `POST /catalog-suggestions/{id}/review` | aceitar aplica o `payload` como K3/K4 |

```ts
CatalogSuggestionDto { id: string; catalog: string; targetId: string | null; payload: object; justification: string;
                       status: "PENDING"|"ACCEPTED"|"REJECTED"; suggestedBy: AuthorRef; createdAt: string; reviewedBy: AuthorRef | null; reviewedAt: string | null; reviewNote: string | null }
CatalogSuggestionReviewRequest { decision: "ACCEPT"|"REJECT"; reviewNote?: string }   // reviewNote obrigatório em REJECT
```
422 `suggestion-already-reviewed`.

### 5.5 Auditoria (RF-W18, RF-B07)
| # | Método e rota | Notas |
|---|---|---|
| L1 | `GET /audit-log` | `entity`, `entityId`, `actorUserId`, `action`, `addressId`, `from`, `to`; `sort=-occurredAt` |

```ts
AuditLogEntryDto { id: number; occurredAt: string; actor: AuthorRef | null; sourceDevice: SourceDevice; correlationId: string | null;
                   action: string; entity: string | null; entityId: string | null; addressId: string | null; changes: object | null; metadata: object | null }
```
Valores de PII de tutor/usuário nunca aparecem (`{"changed": true}`).

### 5.6 LGPD (RF-B12) e exportação para dados (RF-B09)
| # | Método e rota | Notas |
|---|---|---|
| P1 | `GET /tutors/{id}/personal-data` | JSON com tutor + animais + registros clínicos dos animais; grava `audit_log` `EXPORT` |
| P2 | `POST /tutors/{id}/anonymize` | anonimiza `tutor` (nome → "Tutor anonimizado", telefone/e-mail nulos), desativa o usuário `TUTOR` vinculado e anonimiza nome/e-mail dele; apaga valores PII do tutor em `sync_conflict` (`server_value`, `client_value`, `resolved_value` → `{"redacted":true}`) e em `sync_operation` (`response` das operações da entidade `tutor`); força `DELETE` do tutor no próximo pull dos aparelhos; dados clínicos preservados; irreversível |
| X1 | `POST /data-export-runs` | dispara exportação incremental manual |
| X2 | `GET /data-export-runs` | `status`, `from`, `to` |
| X3 | `GET /data-export-runs/{id}` | |

```ts
PersonalDataExport { generatedAt: string; tutor: TutorRef & { createdAt: string };
                     animals: (AnimalDetail & { measurements: MeasurementDto[]; vaccinations: VaccinationDto[]; reproductiveEvents: ReproductiveEventDto[]; feedingExecutions: FeedingExecutionDto[] })[] }
AnonymizeRequest { confirmation: "ANONIMIZAR"; reason: string }
AnonymizeResponse { tutorId: string; anonymizedAt: string; userDeactivated: boolean }
DataExportRunDto { id: string; trigger: "SCHEDULED"|"MANUAL"; triggeredBy: AuthorRef | null; status: "RUNNING"|"SUCCEEDED"|"FAILED";
                   fromServerSeq: number; toServerSeq: number | null; startedAt: string; finishedAt: string | null;
                   rowCounts: Record<string, number> | null; files: { entity: string; path: string; rows: number; sha256: string }[] | null; errorMessage: string | null }
```
X1 → 202 `DataExportRunDto`; 409 `export-already-running`. P2 em tutor já anonimizado → 422 `tutor-already-anonymized`.

---
## 6. Portal: cadastros (`/api/web/v1`)

### 6.1 Empresas e endereços do escopo (filtros "Local")
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| W1 | `GET /companies` | ADMIN, VET, OBSERVER, TUTOR | S-COMPANY; `q` |
| W2 | `GET /addresses` | ADMIN, VET, OBSERVER, TUTOR | S-ADDR; `companyId`, `q` |

Resposta: `Page<{ id; legalName; tradeName }>` e `Page<AddressDto>`. O endereço é da empresa (não é dado pessoal do tutor) e vai completo a todos os perfis com escopo.

### 6.2 Catálogos (leitura) e sugestão
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| W3 | `GET /catalogs` | todos | — |
| W4 | `POST /catalog-suggestions` | VET | — |

W3 → 200 `CatalogBundle` (mesmo DTO de §9.1, sem o parâmetro `version`; aceita `If-None-Match` com a versão → 304).
W4: `CatalogSuggestionCreateRequest { catalog: string; targetId?: string; payload: object; justification: string }` → 201 `CatalogSuggestionDto`.

### 6.3 Tutores (RF-W05, RF-M06)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| T1 | `GET /tutors` | ADMIN, VET | S-TUTORREC; `q` (nome, telefone, e-mail), `companyId` |
| T2 | `GET /tutors/{id}` | ADMIN, VET | S-TUTORREC |
| T3 | `POST /tutors` | ADMIN, VET | S-WRITE na `companyId` |
| T4 | `PATCH /tutors/{id}` | ADMIN, VET | S-TUTORREC; LWW por campo |
| T5 | `DELETE /tutors/{id}` | ADMIN, VET | S-TUTORREC; 422 `tutor-has-animals` |

```ts
TutorDto { id: string; companyId: string; name: string; phone: string | null; email: string | null; animalCount: number; anonymized: boolean; version: number }
TutorCreateRequest { id?: string; companyId: string; name: string; phone?: string; email?: string }
TutorPatchRequest  { baseVersion: number; name?: string; phone?: string | null; email?: string | null }
```
Validação: nome 2..150; telefone `^\+?[0-9 ()-]{8,20}$`; e-mail RFC 5322 simples. Tutor anonimizado não é editável (422 `tutor-anonymized`). O próprio tutor vê seus dados em A6 (`/me`) e P3.

### 6.4 Animais (RF-W05, RF-M05, RF-W07)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| N1 | `GET /animals` | todos | S-TUTOR |
| N2 | `GET /animals/{id}` | todos | S-TUTOR |
| N3 | `POST /animals` | ADMIN, VET, TUTOR | S-WRITE (`addressId`); TUTOR: `tutorId` = o próprio |
| N4 | `PATCH /animals/{id}` | ADMIN, VET, TUTOR (próprios, só se ainda não validado) | S-TUTOR; LWW por campo |
| N5 | `DELETE /animals/{id}` | ADMIN, VET | S-ADDR |
| N6 | `POST /animals/{id}/validate` | VET | S-ADDR |
| N7 | `POST /animals/{id}/identifiers` | ADMIN, VET, TUTOR (próprios) | S-TUTOR |
| N8 | `PATCH /animals/{id}/identifiers/{identifierId}` | ADMIN, VET | S-ADDR |
| N9 | `POST /animals/{id}/coat-changes` | ADMIN, VET | S-ADDR |
| N10 | `GET /animals/{id}/genealogy` | todos | S-TUTOR (ancestrais fora do escopo aparecem só com nome e espécie) |
| N11 | `GET /history/{entity}/{id}` | ADMIN, VET | S-ADDR/S-COMPANY do registro; `entity` ∈ `company`,`address`,`tutor`,`animal` (histórico de alterações do padrão CRUD, §7.2) |

**N1** query: `addressId`, `speciesId`, `tutorId` (não para OBSERVER), `status` (padrão `ACTIVE`), `hasActiveAlerts`, `q` (nome do animal, valor de identificador; nome do tutor só para ADMIN/VET); `sort=name|-updatedAt`. → `Page<AnimalSummary>`.
**N2** → `AnimalDetail`.
**N3/N4**
```ts
AnimalCreateRequest {
  id?: string; name: string; speciesId: string; breedKind: "DEFINED"|"UNDEFINED"|"CROSSBREED"; breedId?: string; breedOriginIds?: string[];
  sex: "MALE"|"FEMALE"|"UNKNOWN"; birthDate?: string; birthDateEstimated?: boolean;
  coatColorId?: string; coatPattern?: string; hairType?: string; markingsDescription?: string;
  tutorId?: string; addressId: string;
  motherId?: string; fatherId?: string;
  motherExternal?: { name: string; registry?: string }; fatherExternal?: { name: string; registry?: string };
  identifiers?: { type: IdentifierType; value: string; appliedAt?: string }[];
}
AnimalPatchRequest = Partial<Omit<AnimalCreateRequest, "id"|"identifiers"|"speciesId">> & { baseVersion: number; status?: "ACTIVE"|"INACTIVE"|"DECEASED" }
```
- 201/200 `AnimalDetail`. Mudança de `addressId` = transferência (exige o novo endereço no escopo; registros clínicos antigos mantêm o `address_id` original).
- 422 `genealogy-invalid` (`errors[]` com `code`: `SELF_ANCESTOR`, `MOTHER_NOT_FEMALE`, `FATHER_NOT_MALE`, `SPECIES_MISMATCH`, `BIRTH_BEFORE_PARENT`); 422 `breed-species-mismatch`; 409 `identifier-already-used` (microchip/SISBOV, `field: "identifiers[0].value"`); 400 `INVALID_FORMAT` (microchip/SISBOV 15 dígitos).
- `TUTOR` não envia campos clínicos (não existem neste DTO); `tutorId` ignorado e forçado ao próprio.
**N6** → 200 `AnimalDetail` (`validatedBy`, `validatedAt`). 422 `already-validated`.
**N7** `AnimalIdentifierCreateRequest { id?; type; value; appliedAt? }` → 201 `AnimalIdentifierDto`. **N8** `{ status: "LOST"|"REPLACED"; replacedById?: string }` → 200.
**N9** `CoatChangeRequest { id?; coatColorId?; coatPattern?; hairType?; markingsDescription?; changedAt: string; note? }` → 201 `CoatHistoryDto { id; coatColor: CodeLabel | null; coatPattern; hairType; markingsDescription; changedAt; note; authorship: Authorship }`; atualiza a pelagem atual do animal.
**N10** query `depth` (1..3, padrão 3) →
```ts
GenealogyNode { animal: AnimalRef & { sex: string; birthDate: string | null; breedName: string | null } | null;
                external: { name: string; registry: string | null } | null; inScope: boolean;
                mother: GenealogyNode | null; father: GenealogyNode | null }
GenealogyResponse { root: GenealogyNode; depth: number; offspring: AnimalRef[] }   // offspring = filhos diretos no escopo
```
**N11** → `Page<AuditLogEntryDto>` (só ações sobre o registro, PII mascarada).

---

## 7. Portal: registros clínicos (`/api/web/v1`)

Regras comuns a toda escrita clínica: perfis de criação `VET` (ADMIN → 403 `admin-cannot-record-clinical`); S-WRITE pelo endereço **atual** do animal; `eventAt` obrigatório e ≤ `now + 5 min` (422 `event-in-future`); `recordedAt` opcional no portal (padrão = agora); `recordedOffline` só via sync; resposta sempre com `authorship`.
Correção (`POST /{recurso}/{id}/corrections`): perfis `VET` (autor ou outro) e `ADMIN`; `correctionReason` obrigatório (5..500); o corpo é o mesmo da criação com os campos corrigidos; `id` opcional. Corrigir versão que já tem correção → aceita e marca ambas `divergentCorrection=true` + `sync_conflict` `DIVERGENT_CORRECTION` (§5.2). Corrigir versão preterida (`rejectedByConflictId`) → 422 `version-rejected`.

### 7.1 Atendimentos (RF-M07, fluxo 1)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| E1 | `GET /encounters` | ADMIN, VET, OBSERVER | S-ADDR (endereço atual do animal); `addressId`, `speciesId`, `animalId`, `vetId`, `status`, `hasAlerts`, `from`, `to`; `sort=-startedAt` |
| E2 | `POST /encounters` | VET | S-WRITE |
| E3 | `GET /encounters/{id}` | ADMIN, VET, OBSERVER, TUTOR | S-TUTOR |
| E4 | `POST /encounters/{id}/measurements` | VET | S-WRITE; atendimento `OPEN` |
| E5 | `POST /encounters/{id}/anamnesis` | VET | S-WRITE; atendimento `OPEN` |
| E6 | `POST /encounters/{id}/finish` | VET | S-WRITE; só o `vetId` do atendimento |

```ts
EncounterCreateRequest { id?: string; animalId: string; reason?: string; startedAt: string }
EncounterDto { id: string; animal: AnimalRef; address: AddressRef; vet: AuthorRef; reason: string | null; notes: string | null;
               status: "OPEN"|"FINISHED"; startedAt: string; finishedAt: string | null; authorship: Authorship;
               measurements: MeasurementDto[];   // versões vigentes, cada uma com previousVersions (§7.3)
               anamnesis: AnamnesisDto | null; alerts: AlertDto[]; version: number;
               references: { quantity: Quantity; min: number | null; max: number | null; unit: string; basis: "REFERENCE_RANGE"|"BREED_WEIGHT"|"BCS_SCALE";
                             rangeCode: string | null; validated: boolean; temperatureRoute: string | null }[] }   // "ref. 60 a 140 bpm" antes de gravar (grupo etário, porte e via já resolvidos)
EncounterFinishRequest { finishedAt?: string; notes?: string }
```
E2 → 201. Um animal pode ter só um atendimento `OPEN` por veterinário (409 `encounter-already-open`, com `detail` contendo o id existente).
E6 → 200 `EncounterDto`; 422 `encounter-empty` se não houver aferição, anamnese nem `notes` (§4.3); 422 `encounter-not-open`.

**E4 aferição** (hidratação e ECC também são aferições)
```ts
MeasurementCreateRequest {
  id?: string; type: MeasurementType; numericValue?: number; unit: string; method?: string;
  details?: object; note?: string; context?: MeasurementContext;   // padrão REST
  eventAt: string; recordedAt?: string; bodyMeasurementTypeId?: string
}
MeasurementCreatedResponse { measurement: MeasurementDto; alerts: AlertDto[] }
```
Fluxo de validação (regra de ouro 5, ADR-004):
1. Formato: `unit` = SI do tipo; `method` obrigatório e do conjunto do tipo (`modelo-dados.md` §3.5); `details` conforme o tipo; `numericValue` obrigatório exceto `BLOOD_PRESSURE` (calculado de `details.readings`) → 400 `validation-error`, com `field` no caminho do valor (`details.readings[1].systolic`).
2. **Limite rígido** (`hard_limit` da espécie, senão global, para cada grandeza alimentada pela aferição; mapeamento em `modelo-dados.md` §3.5): qualquer valor fora → **422** `hard-limit-violation`, nada gravado, um `FieldError` por valor:
```json
{
  "type": "urn:petlives:problem:hard-limit-violation",
  "title": "Valor impossível",
  "status": 422,
  "detail": "Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.",
  "instance": "/api/web/v1/encounters/0192…/measurements",
  "correlationId": "…",
  "errors": [{ "field": "numericValue", "code": "HARD_LIMIT", "message": "Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.",
               "rejectedValue": 398, "min": 30, "max": 45, "unit": "degC", "suggestion": 39.8 }]
}
```
`suggestion` = primeiro `value / d` (d ∈ `suggestion_divisors`) que cai no limite, arredondado a 1 casa (peso: 3 casas; FC e FR: inteiro); `null` se nenhum. O cliente reenvia com o valor sugerido ("Usar valor"). **Peso (REV-04, R-04):** só sugere quando existe peso anterior vigente do animal e o valor sugerido fica a ±30 % dele; entre os candidatos vale o mais próximo do peso anterior; sem peso anterior ou sem candidato plausível, `suggestion = null` (digitar 1000 não vira "100" sem base).
3. **Faixa de referência e regras `RANGE`**: calcula `ageGroup` e `referenceStatus` (via auricular/outra → `NOT_COMPARABLE`, sem regra de faixa nem crítica); avalia as regras `RANGE` aplicáveis (filtros `ageGroups`, `temperatureRoutes`, `breedFlag`; rebaixamento por `context`; substituição: só a de maior severidade por grandeza, ADR-018) e regras `COMPOSITE` do atendimento. **201** `MeasurementCreatedResponse` com `alerts` (vazio se nada disparou). Nunca bloqueia.
4. Após gravar, regras `TREND` da grandeza rodam (ex.: perda de peso) e alertas gerados entram em `alerts`.
"Manter e anotar" (tela 1B) = enviar a mesma aferição com `note`; "Reaferir" = nova aferição (as duas ficam no histórico).
Hidratação: o cliente envia os sinais em `details` e o percentual confirmado em `numericValue`; o servidor recalcula `suggestedPercent`/`hydrationReferenceCode` pela `rule` de `hydration_reference` (a faixa de choque nunca é sugerida) e `deficitMl = peso_kg × % × 10` (peso = última aferição de peso vigente), devolvidos em `details` (informativo). **Sinais opcionais (REV-02/03, R-02/R-07):** `skinTurgor`, `mucousMembranes`, `crtSeconds` e `enophthalmos` podem ser omitidos ("não avaliado"); um sinal não avaliado nunca casa uma faixa, e as faixas que dependem do TPC só valem com `crtSeconds` medido (sem os sinais necessários, não há sugestão). `suggestedPercent` = 0 e `deficitMl` ausente para a faixa abaixo de 5 % (sem desidratação clínica). A tela 1B mostra 4 níveis (Normal/Leve/Moderada/Intensa); a API trabalha com as 6 faixas da semente e o agrupamento visual é do frontend.

**E5 anamnese**
```ts
AnamnesisCreateRequest { id?: string; templateId: string; answers: Record<string, Record<string, unknown>>; freeText?: string; eventAt: string; recordedAt?: string }
AnamnesisDto { id: string; encounterId: string; template: { id: string; code: string; ruleVersion: number }; answers: object; freeText: string | null;
               authorship: Authorship; previousVersionId: string | null; correctionReason: string | null; divergentCorrection: boolean; corrected: boolean }
```
`answers` validado contra `sections` do template (campos `required`, tipos, opções) → 400. Um atendimento tem no máximo uma anamnese vigente (409 `anamnesis-already-recorded`; altere por correção).

### 7.2 Correções (RF-W05, RF-M20, fluxo 2)
| # | Método e rota | Corpo | Resposta |
|---|---|---|---|
| R1 | `POST /measurements/{id}/corrections` | `MeasurementCreateRequest` (sem `type`, herdado) + `correctionReason` | 201 `MeasurementCreatedResponse` (aplica limite rígido; alertas `RANGE` ativos da versão anterior são resolvidos pelo sistema) |
| R2 | `POST /anamneses/{id}/corrections` | `AnamnesisCreateRequest` + `correctionReason` | 201 `AnamnesisDto` |
| R3 | `POST /vaccinations/{id}/corrections` | `VaccinationCreateRequest` + `correctionReason` | 201 `VaccinationDto` |
| R4 | `POST /reproductive-events/{id}/corrections` | `ReproductiveEventCreateRequest` (sem `offspring`) + `correctionReason` | 201 `ReproductiveEventDto` |
| R5 | `POST /feeding-executions/{id}/corrections` | `FeedingExecutionCreateRequest` + `correctionReason` | 201 `FeedingExecutionDto` |
| R6 | `POST /environment-assessments/{id}/corrections` | `EnvironmentAssessmentCreateRequest` + `correctionReason` | 201 `EnvironmentAssessmentDto` |

Perfis: VET, ADMIN (R5 também TUTOR para execuções que ele mesmo marcou). Escopo: S-ADDR do registro original. 404 se `{id}` não existe ou está fora do escopo.

### 7.3 Ficha do animal: linha do tempo e séries (RF-W06, RF-M19, tela 3A)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| H1 | `GET /animals/{id}/timeline` | todos | S-TUTOR |
| H2 | `GET /animals/{id}/series` | todos | S-TUTOR |

**H1** query: `cursor`, `limit` (padrão 4 no portal; máx. 50), `kinds` (lista de `ENCOUNTER`,`VACCINATION`,`REPRODUCTIVE_EVENT`,`FEEDING_EXECUTION`,`FEEDING_PLAN_VERSION`,`COAT_CHANGE`), `from`, `to`. Ordem `eventAt DESC` (ADR-010). → `Page<TimelineItem>`:
```ts
TimelineItem {
  id: string;                      // record_id
  kind: TimelineKind; eventAt: string; recordedAt: string; receivedAt: string;
  author: AuthorRef; sourceDevice: SourceDevice; recordedOffline: boolean;
  corrected: boolean;              // algum registro do item tem versão anterior
  divergentCorrection: boolean;
  encounter?:   { id: string; reason: string | null; status: string; vet: AuthorRef;
                  measurements: TimelineMeasurement[]; anamnesis: (AnamnesisDto & { previousVersions: VersionSnapshot[] }) | null };
  vaccination?: VaccinationDto & { previousVersions: VersionSnapshot[] };
  reproductiveEvent?: ReproductiveEventDto & { previousVersions: VersionSnapshot[] };
  feedingExecution?: FeedingExecutionDto & { foodName: string; plannedQuantity: number; unit: string; previousVersions: VersionSnapshot[] };
  feedingPlanVersion?: FeedingPlanVersionDto;
  coatChange?: CoatHistoryDto;
}
TimelineMeasurement = MeasurementDto & { previousVersions: VersionSnapshot[] }
VersionSnapshot {                   // versão original preservada (bloco "Versão original, preservada")
  id: string; data: object;         // campos de valor da versão (ex.: { numericValue: 23.1, unit: "kg", method: "SCALE" })
  author: AuthorRef; eventAt: string; recordedAt: string; sourceDevice: SourceDevice;
  correctionReason: string | null;  // motivo da correção que a substituiu
  correctedBy: AuthorRef;           // autor da versão seguinte
}
```
`previousVersions` em ordem da mais recente para a original. A correção em si é a versão vigente (com `authorship.author` = quem corrigiu; tela 3A "Dr. Marcos Lemos (correção)").

**H2** query: `type` (`WEIGHT`|`TEMPERATURE`|`BCS`, obrigatório), `from`, `to`. →
```ts
SeriesResponse {
  type: MeasurementType; unit: string;
  current: { value: number; eventAt: string; referenceStatus: string } | null;   // "32,4 kg · 30/09/2026 · dentro da faixa"
  points: { measurementId: string; eventAt: string; ageDays: number | null; value: number; method: string | null; corrected: boolean }[];
  referenceBand: { fromAgeDays: number | null; toAgeDays: number | null; min: number | null; max: number | null; basis: "BREED"|"SPECIES"|"BCS_SCALE"; validated: boolean }[];
}
```
Pontos = versões vigentes; `corrected=true` quando o ponto substituiu outra versão ("anel laranja"). Faixa: `WEIGHT` = `breed.adult_weight_min_kg..max_kg` a partir da idade adulta (`species.young_max_days`); antes disso não há faixa (curvas de crescimento são pós-MVP, então a faixa do filhote no desenho não é reproduzida). `TEMPERATURE` = `reference_range` por grupo etário. `BCS` = `ideal_min..ideal_max` da escala.

Abas da ficha: Histórico = H1+H2+`GET /alerts?animalId=&tab=ACTIVE`; Vacinas = V2; Reprodução = Q2; Plano alimentar = F2/F4; Genealogia = N10.

### 7.4 Vacinação (RF-M14, RF-W09)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| V1 | `POST /vaccinations` | VET | S-WRITE |
| V2 | `GET /animals/{id}/vaccinations` | todos | S-TUTOR |
| V3 | `GET /vaccinations` | ADMIN, VET, OBSERVER | S-ADDR; `vaccineId`, `lotNumber` (rastreio por lote, §4.5.10), `addressId`, `from`, `to` |
| V4 | `GET /vaccinations/agenda` | ADMIN, VET, OBSERVER | S-ADDR; `addressId`, `speciesId`, `status` (`OVERDUE`,`DUE_SOON`,`SCHEDULED`), `horizonDays` (padrão 30) |

```ts
VaccinationCreateRequest { id?: string; animalId: string; encounterId?: string; vaccineId: string; doseProtocolId?: string;
                           doseKind: "SERIES_DOSE"|"BOOSTER"; manufacturer?: string; lotNumber: string; lotExpiryDate?: string;   // SERIES_DOSE exige doseProtocolId
                           route?: string; bodySite?: string; eventAt: string; recordedAt?: string; nextDoseDueDate?: string;
                           milkWithdrawalDays?: number; meatWithdrawalDays?: number }
VaccinationDto { id: string; animal: AnimalRef; vaccine: { id: string; code: string; name: string }; doseKind: string; doseLabel: string;   // label do protocolo ou "Reforço"
                 doseNumber: number | null; milkWithdrawalDays: number | null; meatWithdrawalDays: number | null; withdrawalEndsAt: string | null;
                 milkWithdrawalEndsAt: string | null; meatWithdrawalEndsAt: string | null;   // REV-16: datas separadas
                 manufacturer: string | null; lotNumber: string; lotExpiryDate: string | null; route: string | null; bodySite: string | null;
                 responsibleVet: AuthorRef; nextDoseDueDate: string | null; nextDoseAdjusted: boolean;
                 authorship: Authorship; previousVersionId: string | null; correctionReason: string | null; divergentCorrection: boolean; corrected: boolean }
VaccineAgendaItem { animal: AnimalRef; address: AddressRef; vaccine: { id: string; name: string }; doseLabel: string;
                    dueDate: string; status: "OVERDUE"|"DUE_SOON"|"SCHEDULED"; daysOverdue: number | null; daysUntil: number | null; lastVaccinationId: string }
```
`nextDoseDueDate` ausente → calculado (regra em `modelo-dados.md` §3.6; nulo se `generatesSchedule=false`); informado e diferente do cálculo → `nextDoseAdjusted=true`. `withdrawalEndsAt` = aplicação + maior carência informada (mantido por compatibilidade); `milkWithdrawalEndsAt`/`meatWithdrawalEndsAt` = aplicação + a carência de cada produto (nulos se a carência não foi informada). Próxima dose de série por idade (REV-08): `max(nascimento + idade do passo, aplicação + 14 dias)`; sem nascimento, `aplicação + max(14 dias, diferença de idade entre os passos)`. Vacina inativa no catálogo é aceita (REV-09/R-13): o registro entra no histórico, mas não gera próxima dose nem agenda. 422 `lot-expired` se `lotExpiryDate < eventAt` (bloqueia; não é dado clínico ambíguo). `DUE_SOON` = vence em até `species.vaccine_alert_lead_days` dias (VAC-AGENDA-01); `OVERDUE` = vencida (VAC-AGENDA-02/03). V4 → `Page<VaccineAgendaItem>` ordenado por `dueDate`.

### 7.5 Reprodução (RF-M15, RF-W10, fluxo 4)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| Q1 | `POST /reproductive-events` | VET | S-WRITE |
| Q2 | `GET /animals/{id}/reproduction` | todos | S-TUTOR |
| Q3 | `GET /reproductive-events/expected-births` | ADMIN, VET, OBSERVER | S-ADDR; `addressId`, `speciesId`, `horizonDays` (padrão 60) |

```ts
ReproductiveEventCreateRequest {
  id?: string; animalId: string; encounterId?: string; type: ReproductiveEventType; eventAt: string; recordedAt?: string;
  sireAnimalId?: string; sireExternal?: { name: string; registry?: string }; semenCode?: string; technicianName?: string;
  diagnosisMethod?: "PALPATION"|"ULTRASOUND"|"OTHER"; diagnosisResult?: "POSITIVE"|"NEGATIVE"; gestationalAgeDays?: number;
  birthType?: "EUTOCIC"|"DYSTOCIC"|"CESAREAN"; offspringTotal?: number; offspringAlive?: number; offspringStillborn?: number; note?: string;
  offspring?: { id?: string; name: string; sex: "MALE"|"FEMALE"|"UNKNOWN"; coatColorId?: string; markingsDescription?: string }[]  // só BIRTH; cada item cria um animal
}
ReproductiveEventDto { id: string; animal: AnimalRef; type: ReproductiveEventType; sire: AnimalRef | null; sireExternal: { name: string; registry: string | null } | null;
                       semenCode: string | null; technicianName: string | null; diagnosisMethod: string | null; diagnosisResult: string | null;
                       gestationalAgeDays: number | null; expectedBirthDate: string | null; birthType: string | null;
                       offspringTotal: number | null; offspringAlive: number | null; offspringStillborn: number | null; offspring: AnimalRef[]; note: string | null;
                       authorship: Authorship; previousVersionId: string | null; correctionReason: string | null; divergentCorrection: boolean; corrected: boolean }
ReproductiveStatus { status: "EMPTY"|"BRED"|"PREGNANT"|"POSTPARTUM"|"LACTATING"|"NOT_APPLICABLE"; sinceEventId: string | null; since: string | null;
                     expectedBirthDate: string | null; gestationDay: number | null; gestationLengthDays: number | null }
AnimalReproductionResponse { status: ReproductiveStatus; events: ReproductiveEventDto[] }
ExpectedBirthItem { animal: AnimalRef; address: AddressRef; expectedBirthDate: string; gestationDay: number; gestationLengthDays: number; status: "BRED"|"PREGNANT"; sourceEventId: string }
```
Regras: tipos de fêmea (`NATURAL_MATING`…`ABORTION`) exigem `sex=FEMALE` (422 `invalid-sex-for-event`); reprodutor macho da mesma espécie; `offspringAlive + offspringStillborn = offspringTotal`; `offspring.length ≤ offspringAlive`. `BIRTH` com `offspring` cria os animais (mãe, pai/externo, espécie, endereço herdados; `birthDate` = data do parto; `birthEventId`) na mesma transação (§4.5.9). `expectedBirthDate` e `gestationDay` ("dia 24 de 31") calculados com `gestation_reference` (estado derivado: `modelo-dados.md` §3.7). Q3 → `Page<ExpectedBirthItem>` por `expectedBirthDate`.

### 7.6 Plano alimentar (RF-M16, RF-M17, RF-W08, fluxo 3)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| F1 | `POST /feeding-plans` | VET | S-WRITE |
| F2 | `GET /animals/{id}/feeding-plans` | todos | S-TUTOR |
| F3 | `GET /feeding-plans/{id}` | todos | S-TUTOR |
| F4 | `POST /feeding-plans/{id}/versions` | VET | S-WRITE |
| F5 | `GET /feeding-plans/{id}/occurrences` | todos | S-TUTOR; `from`, `to` (padrão hoje) |
| F6 | `POST /feeding-executions` | ADMIN, VET, TUTOR (próprios animais) | S-TUTOR |
| F7 | `GET /feeding/adherence` | ADMIN, VET, OBSERVER, TUTOR | S-TUTOR; `animalId` ou `addressId`, `from`, `to` (padrão últimos 7 dias) |
| F8 | `GET /feeding-executions/pending` | ADMIN, VET, OBSERVER, TUTOR | S-TUTOR; `addressId`, `speciesId`, `from`, `to` (padrão hoje; máx. 7 dias, aba "Plano alimentar" da agenda) |

```ts
FeedingPlanCreateRequest { id?: string; animalId: string; version: FeedingPlanVersionInput }
FeedingPlanVersionInput  { id?: string; validFrom: string; validTo?: string; goal: FeedingGoal; instructions?: string; prescribedAt: string; recordedAt?: string;
                           changeReason?: string;    // obrigatório em F4
                           items: { id?: string; foodId: string; quantity: number; unit: "g"|"kg"|"mL"; scheduleTimes: string[]; notes?: string }[] }  // ≥1 item, ≥1 horário
FeedingPlanVersionDto { id: string; versionNumber: number; validFrom: string; validTo: string | null; effectiveValidTo: string | null; goal: FeedingGoal;
                        instructions: string | null; prescribedBy: AuthorRef; changeReason: string | null; authorship: Authorship;
                        items: { id: string; food: { id: string; name: string }; quantity: number; unit: string; scheduleTimes: string[]; notes: string | null }[] }
FeedingPlanDto { id: string; animal: AnimalRef; status: "ACTIVE"|"ENDED"; currentVersion: FeedingPlanVersionDto; versions: { id: string; versionNumber: number; validFrom: string; effectiveValidTo: string | null }[] }
FeedingOccurrence { planItemId: string; planVersionId: string; food: { id: string; name: string }; plannedQuantity: number; unit: string; scheduledAt: string;
                    state: "PENDING"|"LATE"|"DONE"|"PARTIAL"|"NOT_DONE"; lateMinutes: number | null; execution: FeedingExecutionDto | null }
FeedingExecutionCreateRequest { id?: string; planItemId: string; scheduledAt: string; status: "DONE"|"PARTIAL"|"NOT_DONE";
                                actualQuantity?: number; notDoneReason?: string; eventAt: string; recordedAt?: string }
FeedingExecutionDto { id: string; planItemId: string; scheduledAt: string; status: string; actualQuantity: number | null; notDoneReason: string | null;
                      authorship: Authorship; previousVersionId: string | null; correctionReason: string | null; divergentCorrection: boolean; corrected: boolean }
AdherenceResponse { from: string; to: string; expected: number; done: number; partial: number; notDone: number; missing: number; adherencePercent: number;
                    byAnimal?: { animal: AnimalRef; expected: number; executed: number; adherencePercent: number }[] }
PendingExecutionItem { animal: AnimalRef; food: { id: string; name: string }; scheduledAt: string; state: "PENDING"|"LATE"; lateMinutes: number | null; planItemId: string }
```
- F1: um plano `ACTIVE` por animal (409 `feeding-plan-already-active`; use F4). F4: nova versão encerra a anterior em `validFrom − 1 dia` (`effectiveValidTo`); histórico e execuções preservados.
- Ocorrências calculadas (ADR-011): cada dia de `validFrom..effectiveValidTo` × `scheduleTimes`. `LATE` = horário previsto já passou sem execução, com `lateMinutes` ("atrasada 40 min"); `PENDING` = ainda não chegou. Os alertas PLANO-EXEC-01/02 (4 h e 24 h) são independentes desse estado.
- F6: `scheduledAt` deve ser uma ocorrência do item (422 `not-a-scheduled-occurrence`); `PARTIAL` exige `actualQuantity`, `NOT_DONE` exige `notDoneReason`. Já marcada: mesmo conteúdo → 200 com o existente; diferente → 409 `execution-already-recorded` (corrija por R5). TUTOR grava com `sourceDevice=TUTOR_PORTAL`.
- Aderência = (`DONE` + `PARTIAL`) ÷ ocorrências previstas já vencidas no período × 100, arredondado a inteiro.
- F8 → `Page<PendingExecutionItem>`: ocorrências do período ainda sem execução (`PENDING` ou `LATE`), ordem `scheduledAt`.

### 7.7 Avaliação ambiental (RF-M18)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| M1 | `POST /environment-assessments` | VET | S-WRITE (`addressId`) |
| M2 | `GET /environment-assessments` | ADMIN, VET, OBSERVER | S-ADDR; `addressId`, `from`, `to` |
| M3 | `GET /environment-assessments/{id}` | ADMIN, VET, OBSERVER | S-ADDR |

```ts
EnvironmentAssessmentCreateRequest { id?: string; addressId: string; eventAt: string; recordedAt?: string; overallNote?: string;
                                     items: { checklistItemId: string; rating: "ADEQUATE"|"PARTIAL"|"INADEQUATE"|"NOT_APPLICABLE"; note?: string }[] }
EnvironmentAssessmentDto { id: string; address: AddressRef; overallNote: string | null;
                           items: { checklistItem: { id: string; code: string; groupLabel: string; label: string; critical: boolean }; rating: string; note: string | null }[];
                           summary: { adequate: number; partial: number; inadequate: number; notApplicable: number };
                           index: { score: number; band: string } | null;     // VET-21; null se itens avaliados < mínimo
                           alerts: AlertDto[];                                 // AMB-IDX-01, AMB-CRIT-01
                           authorship: Authorship; previousVersionId: string | null; correctionReason: string | null; corrected: boolean }
```
Itens únicos por `checklistItemId`; itens ausentes são aceitos (avaliação parcial). Índice = `100 × Σpontos ÷ (2 × itens avaliados sem NOT_APPLICABLE)` com pontos e faixas de `clinical_setting` (VET-21 resolve a pendência do §4.5.14).

---
## 8. Portal: alertas, painel, conflitos, relatórios (`/api/web/v1`)

### 8.1 Central de alertas (RF-W11, fluxo 5, telas 2A e 2B)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| L2 | `GET /alerts` | ADMIN, VET, OBSERVER | S-ADDR |
| L3 | `GET /alerts/{id}` | ADMIN, VET, OBSERVER | S-ADDR |
| L4 | `POST /alerts/{id}/acknowledge` | ADMIN, VET | S-ADDR |
| L5 | `POST /alerts/{id}/resolve` | ADMIN, VET | S-ADDR |
| L6 | `POST /alerts/{id}/dismiss` | ADMIN, VET | S-ADDR |

**L2** query: `tab` = `ACTIVE` ("Em andamento" = `OPEN`+`ACKNOWLEDGED`, padrão) | `DISMISSED` | `RESOLVED`; `severity` (lista), `addressId`, `speciesId`, `animalId`, `ruleCode`, `from`, `to`. Ordem: `ACTIVE` por severidade (`CRITICAL`>`WARNING`>`INFO`) e depois `triggeredAt DESC`; demais abas por data do desfecho DESC. → `Page<AlertDto>`.
**L4** corpo vazio → 200 `AlertDto` (`OPEN → ACKNOWLEDGED`).
**L5** `AlertResolveRequest { note?: string }` → 200 (`OPEN|ACKNOWLEDGED → RESOLVED`).
**L6** `AlertDismissRequest { reasonCode: string; note?: string }` → 200 (`OPEN|ACKNOWLEDGED → DISMISSED`). `reasonCode` de `dismiss_reason` ativo (400 `REQUIRED`/`INVALID_OPTION`); `note` obrigatória se `requiresNote` (400). Grava `audit_log` `STATE_CHANGE` com nome, motivo e horário (texto do modal 2B).
Transição inválida (ex.: reconhecer alerta resolvido) → 409 `invalid-alert-transition`. Concorrência: corpo pode trazer `baseVersion`; divergente → 409 `version-conflict`.
ADMIN pode agir sobre alertas (§4.1 "acesso total"; tratar alerta não é registrar dado clínico; ADR-016).

### 8.2 Painel "Hoje" (tela 2A)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| B1 | `GET /dashboard/today` | ADMIN, VET, OBSERVER | S-ADDR; `addressId`, `speciesId` (filtros "Local" e "Espécie") |

```ts
DashboardTodayResponse {
  date: string;                       // data local (America/Sao_Paulo)
  lastSyncAt: string | null;          // última operação de sync recebida no escopo ("sincronizado às 09:14")
  animals: { activeTotal: number; bySpecies: { speciesId: string; speciesCode: string; namePlural: string; count: number }[] };  // top 3 no cartão
  encounters: { week: number; today: number };
  alerts: { activeTotal: number; critical: number; warning: number; info: number };            // ativos = OPEN + ACKNOWLEDGED
  syncConflicts: { open: number };    // faixa "3 itens em conflito…" (OBSERVER: 0; VET: os próprios; ADMIN: todos)
  sanitaryAgenda: VaccineAgendaItem[];      // até 5: atrasadas primeiro, depois a vencer
  expectedBirths: ExpectedBirthItem[];      // até 5, próximos `horizonDays`=60
  feeding: { adherence7dPercent: number | null; pendingTodayCount: number; pendingToday: PendingExecutionItem[] }  // até 5
}
```
A lista de alertas do painel é L2 com `tab=ACTIVE&limit=5`. "Ver todos" de cada cartão usa V4, Q3 e F8.

### 8.3 Conflitos de sincronização (RF-W12, RF-B04, §5.3)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| S1 | `GET /sync-conflicts` | ADMIN, VET | ADMIN: G; VET: `clientUserId` ou `serverUserId` = ele, e S-ADDR |
| S2 | `GET /sync-conflicts/{id}` | ADMIN, VET | idem |
| S3 | `POST /sync-conflicts/{id}/resolve` | ADMIN, VET | idem |

S1 query: `state` (padrão `OPEN`), `kind`, `entity`, `addressId`, `clientUserId`, `sourceDevice`. Ordem `(entity, entityId, detectedAt)` para o portal agrupar campos do mesmo registro ("2 campos divergentes"). →
```ts
SyncConflictDto { id: string; kind: "FIELD"|"EDIT_AFTER_DELETE"|"DIVERGENT_CORRECTION"; entity: string; entityId: string; entityLabel: string;  // "Pipoca (animal)"
                  field: string | null; fieldLabel: string | null;          // pt-BR
                  serverValue: unknown; clientValue: unknown; currentValue: unknown;
                  competingVersions: { id: string; data: object; author: AuthorRef; recordedAt: string; correctionReason: string | null }[] | null;
                  clientAuthor: AuthorRef; serverAuthor: AuthorRef | null; detectedAt: string; sourceDevice: SourceDevice;
                  state: "OPEN"|"RESOLVED"; resolution: string | null; resolvedValue: unknown; resolvedBy: AuthorRef | null; resolvedAt: string | null }
SyncConflictResolveRequest { resolution: "KEEP_SERVER"|"USE_CLIENT"|"CUSTOM"|"CHOOSE_VERSION"; customValue?: unknown; chosenVersionId?: string }
```
- `FIELD`: aplica o valor escolhido como escrita normal (nova `version`, `field_versions` atualizado, auditoria `CONFLICT_RESOLVE`). `CUSTOM` passa pela mesma validação do PATCH da entidade.
- `EDIT_AFTER_DELETE`: `KEEP_SERVER` mantém excluído; `USE_CLIENT` restaura (`deletedAt=null`) e aplica os campos do cliente.
- `DIVERGENT_CORRECTION`: `CHOOSE_VERSION` com `chosenVersionId` ∈ `competingVersions`; as demais recebem `rejectedByConflictId` e `divergentCorrection` volta a `false` na escolhida.
- Já resolvido → 409 `conflict-already-resolved`. OBSERVER/TUTOR → 403.

### 8.4 Relatórios e exportação (RF-W13, RF-W15)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| G1 | `GET /reports/summary` | ADMIN, VET, OBSERVER, TUTOR | S-TUTOR |
| G2 | `GET /exports/clinical-records` | ADMIN, VET, TUTOR | ADMIN: G; VET: só registros com `created_by` = ele (§4.1); TUTOR: S-TUTOR |

**G1** query: `scope` = `ANIMAL`|`ADDRESS`|`COMPANY` (obrigatório), `id` (do escopo), `from`, `to` (obrigatórios, máx. 366 dias), `speciesId`. TUTOR só `scope=ANIMAL` de animal próprio ou `ADDRESS` (restrito aos próprios animais). →
```ts
ReportSummaryResponse {
  scope: string; id: string; label: string; from: string; to: string;
  animals: { total: number; bySpecies: { speciesCode: string; namePlural: string; count: number }[] };
  encounters: { total: number; byVet: { vet: AuthorRef; count: number }[] };
  measurements: { type: MeasurementType; count: number; outOfRange: number; mean: number | null; min: number | null; max: number | null; unit: string }[];
  alerts: { total: number; bySeverity: Record<Severity, number>; byState: Record<string, number>; byRule: { ruleCode: string; count: number; dismissed: number }[] };
  vaccinations: { applied: number; overdueAtEnd: number };
  reproduction: { births: number; offspringAlive: number; pregnanciesActiveAtEnd: number };
  feeding: { adherencePercent: number | null };
  environment: { assessments: number; lastAssessmentAt: string | null } | null;   // ADDRESS/COMPANY
  weightSeries?: SeriesResponse;   // só scope=ANIMAL
}
```
**G2** query: `format=csv` (único no MVP; PDF pós-MVP), `kind` = `MEASUREMENTS`|`VACCINATIONS`|`REPRODUCTIVE_EVENTS`|`FEEDING_EXECUTIONS`|`ALERTS`, `addressId`, `animalId`, `from`, `to`. → `text/csv; charset=utf-8` (`;` como separador, cabeçalho em pt-BR, decimal com vírgula), `Content-Disposition: attachment`. Inclui todas as versões com colunas `versao_anterior_id` e `motivo_correcao`. Nunca inclui dados pessoais de tutor. Grava `audit_log` `EXPORT`.

### 8.5 Dados do próprio titular (LGPD, tutor)
| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| P3 | `GET /me/personal-data` | TUTOR | próprio |

→ 200 `PersonalDataExport` (mesmo DTO de P1). Grava `audit_log` `EXPORT`.

---

## 9. Mobile e sincronização (`/api/mobile/v1`, RF-B03, RF-B04, §5, skill `sync-contract`)

Autenticação: §4 (A1–A6 neste prefixo). Telas do app não têm rotas próprias: o app lê do banco local alimentado pelo pull.

| # | Método e rota | Perfis | Escopo |
|---|---|---|---|
| Y1 | `GET /catalogs` | VET, OBSERVER, TUTOR | — |
| Y2 | `POST /sync/push` | VET, TUTOR (só `feeding_execution`, `animal`, `animal_identifier`) | S-WRITE por operação |
| Y3 | `GET /sync/pull` | VET, OBSERVER, TUTOR | S-TUTOR, com variante de observador (§2.2) |

ADMIN → 403 nas três (o administrador usa o portal).

### 9.1 Catálogos (Y1)
Query `version` (opcional). Se `version` = `catalog_version.current_version` → 200 `{ version, upToDate: true }`. Senão → 200 `CatalogBundle` completo (substituição integral no aparelho; só linhas `active`):
```ts
CatalogBundle {
  version: number; upToDate: false;
  species: SpeciesDto[]; breeds: BreedDto[]; coatColors: CoatColorDto[]; vaccines: VaccineDto[]; foods: FoodDto[];
  referenceRanges: ReferenceRangeDto[]; hardLimits: HardLimitDto[]; alertRules: AlertRuleDto[];
  bcsScales: { id; code; speciesId; aptitude; name; minScore; maxScore; step; idealMin; idealMax; lowWarning; lowCritical; highWarning; highCritical; ruleVersion; validated }[];
  gestationReferences: { id; code; speciesId; breedId; meanDays; minDays; maxDays; alertDaysBefore; overdueAfterDays; postpartumDays; lactationMaxDays; ruleVersion; validated }[];   // lactationMaxDays: somente leitura (REV-07)
  bodyMeasurementTypes: { id; code; speciesId; name; unit; validated }[];
  weightFormulas: { id; code; speciesId; expression; unit; applicability; expectedErrorPercent; ruleVersion; validated }[];
  breedPredispositions: { id; code; breedId; condition; relatedQuantity; alertRuleCode; validated }[];
  anamnesisTemplates: { id; code; speciesId; sections; ruleVersion; validated }[];
  environmentChecklistItems: { id; code; groupLabel; label; critical; displayOrder }[];
  clinicalSettings: { code; value; ruleVersion; validated }[];       // ENVIRONMENT_SCALE, ENVIRONMENT_INDEX
  dismissReasons: { id; code; label; requiresNote; displayOrder }[];
  hydrationReferences: { id; code; minPercent; maxPercent; signs; rule; ruleVersion; validated }[];
  completenessFields: { id; code; entity; fieldPath; label; weight; speciesId }[];
}
```

### 9.2 Push (Y2)
```ts
SyncPushRequest { deviceId: string; operations: SyncOperation[] }       // sem limite fixo no MVP (§5.4); corpo máx. 5 MB
SyncOperation {
  idempotencyKey: string;            // UUID gerado no aparelho por operação da outbox
  entity: SyncEntity; op: "UPSERT"|"DELETE"; id: string;
  baseVersion: number | null;        // null = criação
  changedFields?: string[];          // cadastros: campos alterados desde baseVersion
  payload: object;                   // mesmo formato do Create/Patch request da entidade (camelCase), sem campos de servidor
  eventAt: string | null; recordedAt: string; recordedOffline: boolean;
}
SyncEntity = "animal"|"tutor"|"animal_identifier"|"coat_history"|"encounter"|"measurement"|"anamnesis"|"vaccination"
           |"reproductive_event"|"feeding_plan"|"feeding_execution"|"environment_assessment"
SyncPushResponse { serverTime: string; results: SyncOperationResult[] }
SyncOperationResult {
  idempotencyKey: string; entity: SyncEntity; id: string;
  status: "APPLIED"|"DUPLICATE"|"CONFLICT"|"REJECTED";
  version: number | null; serverSeq: number | null;
  conflicts?: { conflictId: string; field: string | null; kind: string; serverValue: unknown }[];
  problem?: Problem;                 // REJECTED: mesmo Problem das rotas web (ex.: hard-limit-violation, not-found por escopo)
  alerts?: AlertDto[];               // alertas gerados pelo servidor para aferições aplicadas
}
```
Regras:
- Operações processadas na ordem enviada, cada uma em transação própria; falha de uma não desfaz as outras. HTTP 200 sempre que o lote foi lido (status por operação); 400 só para corpo malformado.
- Idempotência: `(userId, idempotencyKey)` já processada com o mesmo hash → `DUPLICATE` com a resposta original; hash diferente → `REJECTED` `idempotency-key-reuse`.
- Cadastros (`animal`, `tutor`): `baseVersion` + `changedFields` → LWW por campo (`modelo-dados.md` §2.4). Campos sem conflito são aplicados; campos em conflito ficam com o valor do servidor e geram `sync_conflict` `FIELD` → status `CONFLICT` (a operação foi parcialmente aplicada; `version` retornada é a atual). `UPSERT` de registro com `deletedAt` → `sync_conflict` `EDIT_AFTER_DELETE`, `CONFLICT`.
- Clínicos (append-only): `UPSERT` com `id` novo cria; `id` existente com conteúdo igual → `DUPLICATE`; diferente → `REJECTED` `immutable-record`. Correção = `id` novo com `payload.previousVersionId` + `payload.correctionReason`; correção de versão já corrigida → `APPLIED` + `divergentCorrection` + `sync_conflict` `DIVERGENT_CORRECTION` (não bloqueia, §5.2). `DELETE` de clínico → `REJECTED` `immutable-record`.
- `encounter`: `UPSERT` também finaliza (`payload.status="FINISHED"`, `finishedAt`).
- `feeding_plan`: payload = `FeedingPlanCreateRequest` (criação) ou `{ newVersion: FeedingPlanVersionInput }` (nova versão).
- Limite rígido é revalidado: fora → `REJECTED` com `hard-limit-violation` (o app também valida offline com `hardLimits` do catálogo). Faixa de referência é recalculada no servidor e alertas são gerados no servidor (os alertas locais do app são só exibição).
- Escopo: endereço do registro fora de `allowedAddresses` → `REJECTED` `not-found`.
- Grava `sync_operation` e `audit_log` (com `device_id`).

### 9.3 Pull (Y3)
Query: `cursor` (número, `server_seq`; 0 na primeira carga), `limit` (padrão 500, máx. 1000).
```ts
SyncPullResponse { changes: SyncChange[]; nextCursor: number; hasMore: boolean; serverTime: string; catalogVersion: number }
SyncChange { entity: PullEntity; id: string; op: "UPSERT"|"DELETE"; serverSeq: number; version: number; data: object | null }   // DELETE: data null (tombstone)
PullEntity = SyncEntity | "company" | "address" | "alert" | "feeding_plan_version" | "feeding_plan_item" | "sync_conflict"
```
- Retorna linhas com `server_seq > cursor` e `server_txid < pg_snapshot_xmin(pg_current_snapshot())` (ADR-012), ordenadas por `server_seq`, de todas as tabelas sincronizáveis dentro do escopo do usuário.
- `data` = DTO de leitura da entidade (os mesmos da API web, com as variantes do §2).
- Entidades por perfil: `VET` = todas; `OBSERVER` = todas exceto `tutor` e `sync_conflict` (`animal.tutorId` = `null`); `TUTOR` = `company`, `address`, `animal`, `animal_identifier`, `coat_history`, `encounter`, `measurement`, `anamnesis`, `vaccination`, `reproductive_event`, `feeding_plan`, `feeding_plan_version`, `feeding_plan_item`, `feeding_execution` e o próprio `tutor` (nunca `alert`, `sync_conflict`, `environment_assessment`).
- Saída de escopo: (a) vínculo removido (`user_address_link.deleted_at`); (b) animal transferido para endereço fora do escopo (linha de `animal` com `server_seq > cursor` cujo endereço atual não está em `allowedAddresses`); (c) tutor anonimizado. Nesses casos o pull envia `DELETE` (só `entity` e `id`) do animal, dos seus registros e do tutor que não tiver outro animal no escopo, para o aparelho apagar os dados locais.
- `catalogVersion` diferente da local → o app chama Y1.

---

## 10. Catálogo de erros (`type` = `urn:petlives:problem:<slug>`)

| Slug | Status | Quando |
|---|---|---|
| `validation-error` | 400 | formato, obrigatório, enum, unidade (com `errors[]`) |
| `invalid-credentials` | 401 | login |
| `invalid-refresh-token` / `refresh-token-reused` | 401 | refresh |
| `token-expired` / `unauthorized` | 401 | token ausente, inválido ou expirado |
| `forbidden` / `admin-cannot-record-clinical` / `account-inactive` | 403 | perfil não permitido |
| `not-found` | 404 | inexistente **ou fora do escopo** |
| `id-already-used`, `email-already-used`, `document-already-used`, `code-already-used`, `identifier-already-used` | 409 | unicidade |
| `field-conflict` | 409 | edição concorrente no portal (`errors[].code = FIELD_CONFLICT`) |
| `version-conflict` | 409 | `baseVersion` divergente em fluxo (alerta) |
| `invalid-alert-transition`, `conflict-already-resolved`, `encounter-already-open`, `anamnesis-already-recorded`, `feeding-plan-already-active`, `execution-already-recorded`, `export-already-running` | 409 | estado |
| `reset-token-expired` | 410 | |
| `hard-limit-violation` | 422 | limite rígido (com `suggestion`) |
| `encounter-empty`, `encounter-not-open`, `event-in-future`, `genealogy-invalid`, `breed-species-mismatch`, `invalid-sex-for-event`, `not-a-scheduled-occurrence`, `lot-expired`, `invalid-links`, `profile-immutable`, `cannot-delete-self`, `company-has-active-addresses`, `address-has-active-animals`, `tutor-has-animals`, `tutor-anonymized`, `tutor-already-anonymized`, `already-validated`, `suggestion-already-reviewed`, `version-rejected`, `immutable-record`, `idempotency-key-reuse` | 422 | regra de negócio |
| `account-locked` | 423 | bloqueio (campo extra `lockedUntil`) |
| `too-many-requests` | 429 | limite de taxa na autenticação (cabeçalho `Retry-After`, campo extra `retryAfterSeconds`); o nginx também responde 429 nas rotas `/auth/` |
| `internal-error` | 500 | sem detalhe interno; só `correlationId` |

---

## 11. Inventário de rotas

| Grupo | Rotas | Ids |
|---|---|---|
| Autenticação (nos prefixos web e mobile) | 6 | A1–A6 |
| Admin: usuários e vínculos | 6 | U1–U6 |
| Admin: empresas e endereços | 10 | C1–C5, D1–D5 |
| Admin: catálogos e sugestões | 8 | K1–K8 |
| Admin: auditoria | 1 | L1 |
| Admin: LGPD e exportação para dados | 5 | P1, P2, X1–X3 |
| Web: organização e catálogos | 4 | W1–W4 |
| Web: tutores | 5 | T1–T5 |
| Web: animais, genealogia, histórico | 11 | N1–N11 |
| Web: atendimentos e aferições | 6 | E1–E6 |
| Web: correções | 6 | R1–R6 |
| Web: linha do tempo e séries | 2 | H1–H2 |
| Web: vacinação | 4 | V1–V4 |
| Web: reprodução | 3 | Q1–Q3 |
| Web: plano alimentar | 8 | F1–F8 |
| Web: ambiente | 3 | M1–M3 |
| Web: alertas | 5 | L2–L6 |
| Web: painel | 1 | B1 |
| Web: conflitos | 3 | S1–S3 |
| Web: relatórios, exportação, dados do titular | 3 | G1, G2, P3 |
| Mobile: catálogos e sync | 3 | Y1–Y3 |
| **Total** | **103** | |

Rastreabilidade: RF-W01 A1–A6 · W02 U1–U6 · W03 C/D, W1–W2 · W04 K1–K8, W3–W4 · W05 T, N, R · W06 H1–H2 · W07 N10 · W08 F1–F8 · W09 V4 · W10 Q3 · W11 L2–L6 · W12 S1–S3 · W13 G1 · W15 G2 · W16 §2.3 · W17 §2.2 · W18 L1, N11 · B01 prefixos · B02 §1.4 · B03 Y2–Y3 · B04 Y2, S1–S3 · B05 E4, alertas · B06 V, Q, F (cálculos) · B07 `audit_log` · B09 X1–X3 · B11 OpenAPI · B12 P1–P3. Fora do MVP (sem rota): RF-W14/B10 (IA), RF-B08/M21 (anexos), RF-M04, RF-M25–M27.
