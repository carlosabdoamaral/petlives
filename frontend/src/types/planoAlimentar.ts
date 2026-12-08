/** Plano alimentar (contratos §7.6). */
import type { AnimalRef, AuthorRef, Authorship } from './api'
import type { AdherenceResponse } from './agenda'

/** F7: uma só definição, em `agenda.ts` (com `byAnimal` opcional). */
export type { AdherenceResponse }

export type FeedingGoal = 'MAINTENANCE' | 'WEIGHT_GAIN' | 'WEIGHT_LOSS' | 'RECOVERY' | 'GROWTH' | 'GESTATION_LACTATION' | 'OTHER'
export type UnidadeAlimento = 'g' | 'kg' | 'mL'
export type EstadoOcorrencia = 'PENDING' | 'LATE' | 'DONE' | 'PARTIAL' | 'NOT_DONE'
export type StatusExecucao = 'DONE' | 'PARTIAL' | 'NOT_DONE'

export interface FeedingPlanVersionInput {
  id?: string
  validFrom: string
  validTo?: string
  goal: FeedingGoal
  instructions?: string
  prescribedAt: string
  recordedAt?: string
  changeReason?: string
  items: { id?: string; foodId: string; quantity: number; unit: UnidadeAlimento; scheduleTimes: string[]; notes?: string }[]
}

export interface FeedingPlanCreateRequest {
  id?: string
  animalId: string
  version: FeedingPlanVersionInput
}

export interface FeedingPlanVersionDto {
  id: string
  versionNumber: number
  validFrom: string
  validTo: string | null
  effectiveValidTo: string | null
  goal: FeedingGoal
  instructions: string | null
  prescribedBy: AuthorRef
  changeReason: string | null
  authorship: Authorship
  items: { id: string; food: { id: string; name: string }; quantity: number; unit: string; scheduleTimes: string[]; notes: string | null }[]
}

export interface FeedingPlanDto {
  id: string
  animal: AnimalRef
  status: 'ACTIVE' | 'ENDED'
  currentVersion: FeedingPlanVersionDto
  versions: { id: string; versionNumber: number; validFrom: string; effectiveValidTo: string | null }[]
}

export interface FeedingExecutionDto {
  id: string
  planItemId: string
  scheduledAt: string
  status: StatusExecucao
  actualQuantity: number | null
  notDoneReason: string | null
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  divergentCorrection: boolean
  corrected: boolean
}

export interface FeedingOccurrence {
  planItemId: string
  planVersionId: string
  food: { id: string; name: string }
  plannedQuantity: number
  unit: string
  scheduledAt: string
  state: EstadoOcorrencia
  lateMinutes: number | null
  execution: FeedingExecutionDto | null
}

export interface FeedingExecutionCreateRequest {
  id?: string
  planItemId: string
  scheduledAt: string
  status: StatusExecucao
  actualQuantity?: number
  notDoneReason?: string
  eventAt: string
  recordedAt?: string
}

/** R5: corpo da criação + `correctionReason` (5 a 500 caracteres). */
export type FeedingExecutionCorrectionRequest = FeedingExecutionCreateRequest & { correctionReason: string }
