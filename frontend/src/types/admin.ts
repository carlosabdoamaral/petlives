/**
 * Tipos da administração (contratos §5 e §6.1 a §6.3): usuários, empresas, endereços, tutores, catálogos,
 * sugestões, auditoria, LGPD e exportação para dados.
 * Declarados com `type` (não `interface`) para serem atribuíveis a `Record<string, unknown>` nas listas e formulários CRUD.
 */
import type { AddressRef, AuthorRef, Perfil, SourceDevice } from './api'

export type StatusCadastro = 'ACTIVE' | 'INACTIVE'

// ---------------------------------------------------------------- §5.1 usuários

export type UserDto = {
  id: string
  name: string
  email: string
  profile: Perfil
  status: StatusCadastro
  tutorId: string | null
  companies: { id: string; name: string }[]
  addresses: AddressRef[]
  lockedUntil: string | null
  lastLoginAt: string | null
  version: number
}
export type UserCreateRequest = { id?: string; name: string; email: string; profile: Perfil; tutorId?: string; companyIds: string[]; addressIds: string[] }
export type UserPatchRequest = { baseVersion: number; name?: string; email?: string; status?: StatusCadastro; tutorId?: string | null }
export type UserLinksRequest = { companyIds: string[]; addressIds: string[] }

// ---------------------------------------------------------------- §5.2 empresas e endereços

export type TipoDocumento = 'CNPJ' | 'CPF' | 'OTHER'
export type TipoEndereco = 'FARM' | 'PRODUCTION_UNIT' | 'LABORATORY' | 'CLINIC' | 'STUD_FARM' | 'OTHER'

export type AddressDto = {
  id: string
  companyId: string
  name: string
  type: TipoEndereco
  street: string | null
  number: string | null
  complement: string | null
  district: string | null
  city: string
  state: string
  country: string
  postalCode: string | null
  latitude: number | null
  longitude: number | null
  status: StatusCadastro
  version: number
}
export type AddressCreateRequest = Omit<AddressDto, 'id' | 'version'> & { id?: string }
export type AddressPatchRequest = Partial<Omit<AddressCreateRequest, 'companyId'>> & { baseVersion: number }

export type CompanyDto = {
  id: string
  legalName: string
  tradeName: string | null
  documentType: TipoDocumento | null
  documentNumber: string | null
  contactEmail: string | null
  contactPhone: string | null
  status: StatusCadastro
  version: number
  addresses?: AddressDto[]
}
export type CompanyCreateRequest = Omit<CompanyDto, 'id' | 'version' | 'addresses'> & { id?: string }
export type CompanyPatchRequest = Partial<CompanyCreateRequest> & { baseVersion: number }

/** §6.1 W1: empresas do escopo (leitura para todos os perfis). */
export type CompanyRef = { id: string; legalName: string; tradeName: string | null }

// ---------------------------------------------------------------- §6.3 tutores

export type TutorDto = {
  id: string
  companyId: string
  name: string
  phone: string | null
  email: string | null
  animalCount: number
  anonymized: boolean
  version: number
}
export type TutorCreateRequest = { id?: string; companyId: string; name: string; phone?: string; email?: string }
export type TutorPatchRequest = { baseVersion: number; name?: string; phone?: string | null; email?: string | null }

/** §6.4 N11: histórico de alterações de cadastro (empresa, endereço, tutor, animal). */
export type EntidadeHistorico = 'company' | 'address' | 'tutor' | 'animal'

// ---------------------------------------------------------------- §5.3 catálogos

export type Quantity =
  | 'TEMPERATURE'
  | 'HEART_RATE'
  | 'RESPIRATORY_RATE'
  | 'RESPIRATORY_PATTERN'
  | 'SYSTOLIC_BP'
  | 'DIASTOLIC_BP'
  | 'MEAN_BP'
  | 'CRT'
  | 'WEIGHT'
  | 'BCS'
  | 'HYDRATION_PERCENT'
  | 'BODY_MEASUREMENT'
  | 'AMBIENT_TEMPERATURE'
  | 'ENVIRONMENT_INDEX'
  | 'ENVIRONMENT_ITEM'
export type AgeGroup = 'NEONATE' | 'YOUNG' | 'ADULT'
export type TipoRegra = 'RANGE' | 'TREND' | 'SCHEDULE'

/** Nome do catálogo na API administrativa (K1 a K6). */
export type NomeCatalogoApi = 'species' | 'breeds' | 'coat-colors' | 'vaccines' | 'foods' | 'reference-ranges' | 'hard-limits' | 'alert-rules'

/** Linha genérica de catálogo: campos comuns + campos próprios de cada catálogo (§5.3). */
export type ItemCatalogo = {
  id: string
  code: string
  active: boolean
  version: number
  ruleVersion?: number
  retiredAt?: string | null
  validated?: boolean
  validatedBy?: AuthorRef | null
  validatedAt?: string | null
  source?: string | null
  [campo: string]: unknown
}

export type DoseVacina = { id?: string; code: string; doseNumber: number; label: string; ageWeeks: number | null; intervalDaysFromPrevious: number | null }

export type FiltrosCatalogo = {
  q?: string
  speciesId?: string
  active?: boolean
  validated?: boolean
  includeRetired?: boolean
}

/** Resposta do PATCH K4: `criouVersao` = catálogo versionado (201, nova linha `ruleVersion + 1`). */
export type ResultadoEdicaoCatalogo = { item: ItemCatalogo; criouVersao: boolean }

// ---------------------------------------------------------------- §5.4 sugestões

export type StatusSugestao = 'PENDING' | 'ACCEPTED' | 'REJECTED'
export type CatalogSuggestionDto = {
  id: string
  catalog: string
  targetId: string | null
  payload: Record<string, unknown>
  justification: string
  status: StatusSugestao
  suggestedBy: AuthorRef
  createdAt: string
  reviewedBy: AuthorRef | null
  reviewedAt: string | null
  reviewNote: string | null
}
export type CatalogSuggestionCreateRequest = { catalog: string; targetId?: string; payload: Record<string, unknown>; justification: string }
export type CatalogSuggestionReviewRequest = { decision: 'ACCEPT' | 'REJECT'; reviewNote?: string }

/** §9.1: parte do `CatalogBundle` (W3) usada pelo portal. Linhas só `active`. */
export type PacoteCatalogos = {
  version: number
  upToDate?: boolean
  [chave: string]: unknown
}

// ---------------------------------------------------------------- §5.5 auditoria

export type AuditLogEntryDto = {
  id: number
  occurredAt: string
  actor: AuthorRef | null
  sourceDevice: SourceDevice
  correlationId: string | null
  action: string
  entity: string | null
  entityId: string | null
  addressId: string | null
  changes: Record<string, unknown> | null
  metadata: Record<string, unknown> | null
}
export type FiltrosAuditoria = {
  entity?: string
  entityId?: string
  actorUserId?: string
  action?: string
  addressId?: string
  from?: string
  to?: string
}

// ---------------------------------------------------------------- §5.6 LGPD e exportação

export type AnonymizeRequest = { confirmation: 'ANONIMIZAR'; reason: string }
export type AnonymizeResponse = { tutorId: string; anonymizedAt: string; userDeactivated: boolean }

/** P1 e P3: dados pessoais do titular (estrutura aberta: animais, aferições, vacinas etc.). */
export type PersonalDataExport = {
  generatedAt: string
  tutor: { id: string; name: string; phone: string | null; email: string | null; createdAt: string }
  animals: Record<string, unknown>[]
}

export type StatusExportacao = 'RUNNING' | 'SUCCEEDED' | 'FAILED'
export type DataExportRunDto = {
  id: string
  trigger: 'SCHEDULED' | 'MANUAL'
  triggeredBy: AuthorRef | null
  status: StatusExportacao
  fromServerSeq: number
  toServerSeq: number | null
  startedAt: string
  finishedAt: string | null
  rowCounts: Record<string, number> | null
  files: { entity: string; path: string; rows: number; sha256: string }[] | null
  errorMessage: string | null
}
