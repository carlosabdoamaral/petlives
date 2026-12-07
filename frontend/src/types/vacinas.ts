/** Vacinação (contratos §7.4). */
import type { AnimalRef, AuthorRef, Authorship } from './api'

export type TipoDose = 'SERIES_DOSE' | 'BOOSTER'

export interface VaccinationCreateRequest {
  id?: string
  animalId: string
  encounterId?: string
  vaccineId: string
  doseProtocolId?: string
  doseKind: TipoDose
  manufacturer?: string
  lotNumber: string
  lotExpiryDate?: string
  route?: string
  bodySite?: string
  eventAt: string
  recordedAt?: string
  nextDoseDueDate?: string
  milkWithdrawalDays?: number
  meatWithdrawalDays?: number
}

export interface VaccinationDto {
  id: string
  animal: AnimalRef
  vaccine: { id: string; code: string; name: string }
  doseKind: string
  doseLabel: string
  doseNumber: number | null
  milkWithdrawalDays: number | null
  meatWithdrawalDays: number | null
  withdrawalEndsAt: string | null
  manufacturer: string | null
  lotNumber: string
  lotExpiryDate: string | null
  route: string | null
  bodySite: string | null
  responsibleVet: AuthorRef
  nextDoseDueDate: string | null
  nextDoseAdjusted: boolean
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  divergentCorrection: boolean
  corrected: boolean
}

/** R3: corpo da criação + `correctionReason` (5 a 500 caracteres). */
export type VaccinationCorrectionRequest = VaccinationCreateRequest & { correctionReason: string }
