/** DTOs da central de alertas (contratos §3 `AlertDto` e §8.1). Enums básicos ficam em `alerta.ts`. */
import type { AddressRef, AnimalRef, AuthorRef, CodeLabel } from './api'
import type { AlertState, AlertType, Severity } from './alerta'
import type { MotivoDescarte } from './catalogo'

export type MeasurementType =
  | 'TEMPERATURE'
  | 'HEART_RATE'
  | 'RESPIRATORY_RATE'
  | 'BLOOD_PRESSURE'
  | 'CRT'
  | 'WEIGHT'
  | 'BCS'
  | 'HYDRATION'
  | 'BODY_MEASUREMENT'

export interface AlertDto {
  id: string
  ruleCode: string
  ruleVersion: number
  ruleDescription: string
  ruleValidated: boolean
  type: AlertType
  severity: Severity
  state: AlertState
  /** null só em alertas de ambiente. */
  animal: AnimalRef | null
  address: AddressRef
  environmentAssessmentId: string | null
  encounterId: string | null
  /** Severidade rebaixada pelo contexto da aferição. */
  downgraded: boolean
  /** "temperatura 39,8 °C", "perda de peso de 8% em 14 dias". */
  summary: string
  measurementId: string | null
  measurementType: MeasurementType | null
  observedValue: number | null
  unit: string | null
  context: Record<string, unknown>
  triggeredAt: string
  acknowledged: { by: AuthorRef; at: string } | null
  resolved: { by: AuthorRef | null; at: string; note: string | null } | null
  dismissed: { by: AuthorRef; at: string; reason: CodeLabel; note: string | null } | null
  version: number
}

/** Abas da Central de alertas (L2 `tab`): "Em andamento" = OPEN + ACKNOWLEDGED. */
export type AbaAlertas = 'ACTIVE' | 'DISMISSED' | 'RESOLVED'

/** Motivo de descarte (catálogo `dismissReasons`): definido em `catalogo.ts`. */
export type { MotivoDescarte }

/** L6. `baseVersion` opcional (§8.1: divergente gera 409 `version-conflict`). */
export interface AlertDismissRequest {
  reasonCode: string
  note?: string
  baseVersion?: number
}
export interface AlertResolveRequest {
  note?: string
  baseVersion?: number
}

/** Dados emitidos pelo modal "Descartar alerta". */
export interface DadosDescarte {
  reasonCode: string
  note: string
}

export interface FiltroAlertas {
  tab: AbaAlertas
  addressId?: string
  speciesId?: string
  /** L2 aceita `animalId` (alertas de um animal, na ficha). */
  animalId?: string
  limit?: number
}
