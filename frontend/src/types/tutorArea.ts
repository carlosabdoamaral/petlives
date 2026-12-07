/**
 * Área do tutor (contratos §6.4 N1/N2, §7.3 H2, §7.4 V2, §7.6 F2/F5/F6/F8/R5). Só o que o perfil TUTOR recebe:
 * sem alertas, sem faixa de referência e sem dados de outros animais. Nomes com sufixo "Tutor" para não colidir
 * com os tipos completos dos módulos clínicos.
 */
import type { AddressRef, AnimalRef, Authorship } from './api'

export type AnimalResumoTutor = {
  id: string
  name: string
  species: { id: string; code: string; name: string }
  breed: { id: string; name: string } | null
  breedKind: 'DEFINED' | 'UNDEFINED' | 'CROSSBREED'
  sex: 'MALE' | 'FEMALE' | 'UNKNOWN'
  birthDate: string | null
  birthDateEstimated: boolean
  ageMonths: number | null
  address: AddressRef
  status: 'ACTIVE' | 'INACTIVE' | 'DECEASED'
  validated: boolean
}

export type AnimalDetalheTutor = AnimalResumoTutor & {
  version: number
  coat: { color: { code: string; label: string } | null; pattern: string | null; hairType: string | null; markingsDescription: string | null }
  identifiers: { id: string; type: string; value: string; appliedAt: string | null; status: string }[]
}

export type VacinacaoTutor = {
  id: string
  animal: AnimalRef
  vaccine: { id: string; code: string; name: string }
  doseKind: string
  doseLabel: string
  doseNumber: number | null
  lotNumber: string
  manufacturer: string | null
  responsibleVet: { id: string | null; name: string | null }
  nextDoseDueDate: string | null
  withdrawalEndsAt: string | null
  authorship: Authorship
  corrected: boolean
}

export type EstadoOcorrencia = 'PENDING' | 'LATE' | 'DONE' | 'PARTIAL' | 'NOT_DONE'
export type StatusExecucao = 'DONE' | 'PARTIAL' | 'NOT_DONE'

export type ExecucaoAlimentarTutor = {
  id: string
  planItemId: string
  scheduledAt: string
  status: StatusExecucao
  actualQuantity: number | null
  notDoneReason: string | null
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  corrected: boolean
}

export type OcorrenciaAlimentar = {
  planItemId: string
  planVersionId: string
  food: { id: string; name: string }
  plannedQuantity: number
  unit: string
  scheduledAt: string
  state: EstadoOcorrencia
  lateMinutes: number | null
  execution: ExecucaoAlimentarTutor | null
}

export type VersaoPlanoTutor = {
  id: string
  versionNumber: number
  validFrom: string
  validTo: string | null
  effectiveValidTo: string | null
  goal: string
  instructions: string | null
  items: { id: string; food: { id: string; name: string }; quantity: number; unit: string; scheduleTimes: string[]; notes: string | null }[]
}

export type PlanoAlimentarTutor = {
  id: string
  animal: AnimalRef
  status: 'ACTIVE' | 'ENDED'
  currentVersion: VersaoPlanoTutor
}

export type FeedingExecutionCreateRequest = {
  id?: string
  planItemId: string
  scheduledAt: string
  status: StatusExecucao
  actualQuantity?: number
  notDoneReason?: string
  eventAt: string
}
export type FeedingExecutionCorrectionRequest = FeedingExecutionCreateRequest & { correctionReason: string }

export type PendenteAlimentar = {
  animal: AnimalRef
  food: { id: string; name: string }
  scheduledAt: string
  state: 'PENDING' | 'LATE'
  lateMinutes: number | null
  planItemId: string
}

export type SeriePesoTutor = {
  type: string
  unit: string
  current: { value: number; eventAt: string } | null
  points: { measurementId: string; eventAt: string; ageDays: number | null; value: number; method: string | null; corrected: boolean }[]
}

/** Resumo calculado para o cartão de "Meus animais". */
export type ResumoCartaoAnimal = {
  proximaVacina: { nome: string; data: string } | null
  pendentesHoje: number
  atrasadasHoje: number
}
