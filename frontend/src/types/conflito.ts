/** Central de conflitos de sincronização (contratos §8.3). */
import type { AuthorRef, SourceDevice } from './api'

export type TipoConflito = 'FIELD' | 'EDIT_AFTER_DELETE' | 'DIVERGENT_CORRECTION'
export type EstadoConflito = 'OPEN' | 'RESOLVED'
export type ResolucaoConflito = 'KEEP_SERVER' | 'USE_CLIENT' | 'CUSTOM' | 'CHOOSE_VERSION'

export interface VersaoConcorrente {
  id: string
  data: Record<string, unknown>
  author: AuthorRef
  recordedAt: string
  correctionReason: string | null
}

export interface SyncConflictDto {
  id: string
  kind: TipoConflito
  entity: string
  entityId: string
  /** "Pipoca (animal)". */
  entityLabel: string
  field: string | null
  /** pt-BR. */
  fieldLabel: string | null
  serverValue: unknown
  clientValue: unknown
  currentValue: unknown
  competingVersions: VersaoConcorrente[] | null
  clientAuthor: AuthorRef
  serverAuthor: AuthorRef | null
  detectedAt: string
  sourceDevice: SourceDevice
  state: EstadoConflito
  resolution: ResolucaoConflito | string | null
  resolvedValue: unknown
  resolvedBy: AuthorRef | null
  resolvedAt: string | null
}

export interface SyncConflictResolveRequest {
  resolution: ResolucaoConflito
  customValue?: unknown
  chosenVersionId?: string
}

/** Escolha do usuário para um conflito: o valor do servidor, o do dispositivo ou uma versão concorrente. */
export type EscolhaConflito =
  | { resolution: 'KEEP_SERVER' }
  | { resolution: 'USE_CLIENT' }
  | { resolution: 'CHOOSE_VERSION'; chosenVersionId: string }

/** Conflitos do mesmo registro, agrupados para "2 campos divergentes". */
export interface GrupoConflito {
  chave: string
  entity: string
  entityId: string
  entityLabel: string
  conflitos: SyncConflictDto[]
  clientAuthor: AuthorRef
  sourceDevice: SourceDevice
  detectedAt: string
}

export interface FiltroConflitos {
  state: EstadoConflito
  entity?: string
  addressId?: string
  sourceDevice?: string
}
