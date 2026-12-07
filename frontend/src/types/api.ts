/** Tipos do contrato de API (docs/contratos-api.md §1 a §3). Nomes de campos e enums iguais aos do backend. */

/** §1.2: toda listagem usa cursor opaco. */
export interface Page<T> {
  items: T[]
  nextCursor: string | null
  /** Total do filtro dentro do escopo; alimenta "Carregar anteriores (N)". */
  totalCount: number
}

/** Parâmetros comuns de listagem (§1.2). */
export interface ParametrosLista {
  cursor?: string | null
  /** Padrão 20, máximo 100. */
  limit?: number
  q?: string
  sort?: string
  [filtro: string]: string | number | boolean | null | undefined
}

/** §1.3: item de `Problem.errors`. */
export interface FieldError {
  /** Caminho camelCase ("numericValue", "items[0].quantity"). */
  field: string
  /** "REQUIRED", "INVALID_FORMAT", "HARD_LIMIT", "OUT_OF_SCOPE", "UNIQUE", "FIELD_CONFLICT"... */
  code: string
  message: string
  rejectedValue?: unknown
  /** Só em HARD_LIMIT. */
  min?: number
  max?: number
  unit?: string
  /** HARD_LIMIT: 398 vira 39.8. */
  suggestion?: number | null
}

/** §1.3: corpo `application/problem+json` (RFC 7807). Campos de extensão (ex.: `lockedUntil`) ficam em `extensoes`. */
export interface Problem {
  type: string
  title: string
  status: number
  detail: string | null
  instance: string
  correlationId: string
  errors?: FieldError[]
}

/** §2.1 referências comuns. */
export type Perfil = 'ADMIN' | 'VET' | 'OBSERVER' | 'TUTOR'
export type SourceDevice = 'APP_ANDROID' | 'APP_IOS' | 'WEB_PORTAL' | 'TUTOR_PORTAL' | 'SYSTEM'

export interface AuthorRef {
  id: string | null
  name: string | null
  profile: Perfil | null
}

export interface Authorship {
  author: AuthorRef
  eventAt: string
  recordedAt: string
  receivedAt: string
  sourceDevice: SourceDevice
  recordedOffline: boolean
}

export interface AnimalRef {
  id: string
  name: string
  speciesCode: string
  speciesName: string
}

export interface AddressRef {
  id: string
  name: string
  companyId: string
}

export interface TutorRef {
  id: string
  name: string
  phone: string | null
  email: string | null
}

export interface CodeLabel {
  code: string
  label: string
}
