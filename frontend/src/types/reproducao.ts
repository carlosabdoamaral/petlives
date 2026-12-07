/** Reprodução (contratos §7.5). */
import type { AnimalRef, Authorship } from './api'

export type TipoEventoReprodutivo =
  | 'HEAT'
  | 'NATURAL_MATING'
  | 'ARTIFICIAL_INSEMINATION'
  | 'PREGNANCY_DIAGNOSIS'
  | 'BIRTH'
  | 'ABORTION'
  | 'WEANING'

export type StatusReprodutivo = 'EMPTY' | 'BRED' | 'PREGNANT' | 'POSTPARTUM' | 'LACTATING' | 'NOT_APPLICABLE'

export interface ReproductiveStatus {
  status: StatusReprodutivo
  sinceEventId: string | null
  since: string | null
  expectedBirthDate: string | null
  gestationDay: number | null
  gestationLengthDays: number | null
}

export interface ReproductiveEventCreateRequest {
  id?: string
  animalId: string
  encounterId?: string
  type: TipoEventoReprodutivo
  eventAt: string
  recordedAt?: string
  sireAnimalId?: string
  sireExternal?: { name: string; registry?: string }
  semenCode?: string
  technicianName?: string
  diagnosisMethod?: 'PALPATION' | 'ULTRASOUND' | 'OTHER'
  diagnosisResult?: 'POSITIVE' | 'NEGATIVE'
  gestationalAgeDays?: number
  birthType?: 'EUTOCIC' | 'DYSTOCIC' | 'CESAREAN'
  offspringTotal?: number
  offspringAlive?: number
  offspringStillborn?: number
  note?: string
  offspring?: { id?: string; name: string; sex: 'MALE' | 'FEMALE' | 'UNKNOWN'; coatColorId?: string; markingsDescription?: string }[]
}

export interface ReproductiveEventDto {
  id: string
  animal: AnimalRef
  type: TipoEventoReprodutivo
  sire: AnimalRef | null
  sireExternal: { name: string; registry: string | null } | null
  semenCode: string | null
  technicianName: string | null
  diagnosisMethod: string | null
  diagnosisResult: string | null
  gestationalAgeDays: number | null
  expectedBirthDate: string | null
  birthType: string | null
  offspringTotal: number | null
  offspringAlive: number | null
  offspringStillborn: number | null
  offspring: AnimalRef[]
  note: string | null
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  divergentCorrection: boolean
  corrected: boolean
}

export interface AnimalReproductionResponse {
  status: ReproductiveStatus
  events: ReproductiveEventDto[]
}

/** R4: corpo da criação, sem `offspring` (a correção não cria filhotes), + `correctionReason` (5 a 500 caracteres). */
export type ReproductiveEventCorrectionRequest = Omit<ReproductiveEventCreateRequest, 'offspring'> & { correctionReason: string }
