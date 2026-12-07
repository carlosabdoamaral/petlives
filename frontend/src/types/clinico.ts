/** Registros clínicos, atendimento, linha do tempo e séries (contratos §3, §7.1 a §7.3, §8.1). */
import type { AddressRef, AnimalRef, AuthorRef, Authorship, CodeLabel, SourceDevice } from './api'
import type { AlertDto, MeasurementType } from './alertaDto'
import type { ReproductiveEventDto } from './reproducao'
import type { VaccinationDto } from './vacinas'
import type { FeedingExecutionDto, FeedingPlanVersionDto } from './planoAlimentar'

/** `AlertDto` e `MeasurementType` têm uma só definição, em `alertaDto.ts`. */
export type { AlertDto, MeasurementType }
export type MeasurementContext = 'REST' | 'POST_EXERCISE' | 'RESTRAINT_STRESS' | 'HOT_ENVIRONMENT' | 'POST_TRANSPORT'
export type AgeGroup = 'NEONATE' | 'YOUNG' | 'ADULT'
export type ReferenceStatus = 'BELOW' | 'WITHIN' | 'ABOVE' | 'NO_REFERENCE' | 'NOT_COMPARABLE'
export type TimelineKind = 'ENCOUNTER' | 'VACCINATION' | 'REPRODUCTIVE_EVENT' | 'FEEDING_EXECUTION' | 'FEEDING_PLAN_VERSION' | 'COAT_CHANGE'
export type BasisReferencia = 'REFERENCE_RANGE' | 'BREED_WEIGHT' | 'BCS_SCALE'

export interface MeasurementReference {
  min: number | null
  max: number | null
  unit: string
  validated: boolean
  rangeCode: string | null
  basis: BasisReferencia
}

export interface MeasurementDto {
  id: string
  encounterId: string
  animalId: string
  type: MeasurementType
  numericValue: number | null
  unit: string
  method: string | null
  details: Record<string, unknown>
  note: string | null
  context: MeasurementContext
  ageGroup: AgeGroup
  referenceStatus: ReferenceStatus
  reference: MeasurementReference | null
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  divergentCorrection: boolean
  corrected: boolean
}

export interface MeasurementCreateRequest {
  id?: string
  type: MeasurementType
  numericValue?: number
  unit: string
  method?: string
  details?: Record<string, unknown>
  note?: string
  context?: MeasurementContext
  eventAt: string
  recordedAt?: string
  bodyMeasurementTypeId?: string
}

/** Correção (R1): corpo da criação sem `type` + motivo. */
export type MeasurementCorrectionRequest = Omit<MeasurementCreateRequest, 'type'> & { correctionReason: string }

export interface MeasurementCreatedResponse {
  measurement: MeasurementDto
  alerts: AlertDto[]
}

export interface AnamnesisCreateRequest {
  id?: string
  templateId: string
  answers: Record<string, Record<string, unknown>>
  freeText?: string
  eventAt: string
  recordedAt?: string
}

export interface AnamnesisDto {
  id: string
  encounterId: string
  template: { id: string; code: string; ruleVersion: number }
  answers: Record<string, Record<string, unknown>>
  freeText: string | null
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  divergentCorrection: boolean
  corrected: boolean
}

export type QuantidadeReferencia = 'TEMPERATURE' | 'HEART_RATE' | 'RESPIRATORY_RATE' | 'RESPIRATORY_PATTERN' | 'SYSTOLIC_BP' | 'DIASTOLIC_BP' | 'MEAN_BP' | 'CRT' | 'WEIGHT' | 'BCS' | 'HYDRATION_PERCENT' | 'BODY_MEASUREMENT'

export interface ReferenciaAtendimento {
  quantity: QuantidadeReferencia | string
  min: number | null
  max: number | null
  unit: string
  basis: BasisReferencia
  rangeCode: string | null
  validated: boolean
  temperatureRoute: string | null
}

export interface EncounterCreateRequest {
  id?: string
  animalId: string
  reason?: string
  startedAt: string
}

export interface EncounterDto {
  id: string
  animal: AnimalRef
  address: AddressRef
  vet: AuthorRef
  reason: string | null
  notes: string | null
  status: 'OPEN' | 'FINISHED'
  startedAt: string
  finishedAt: string | null
  authorship: Authorship
  measurements: MeasurementDto[]
  anamnesis: AnamnesisDto | null
  alerts: AlertDto[]
  version: number
  references: ReferenciaAtendimento[]
}

export interface EncounterFinishRequest {
  finishedAt?: string
  notes?: string
}

export interface VersionSnapshot {
  id: string
  data: Record<string, unknown>
  author: AuthorRef
  eventAt: string
  recordedAt: string
  sourceDevice: SourceDevice
  correctionReason: string | null
  correctedBy: AuthorRef
}

export type TimelineMeasurement = MeasurementDto & { previousVersions: VersionSnapshot[] }

export interface CoatHistoryDto {
  id: string
  coatColor: CodeLabel | null
  coatPattern: string | null
  hairType: string | null
  markingsDescription: string | null
  changedAt: string
  note: string | null
  authorship: Authorship
}

export interface TimelineItem {
  id: string
  kind: TimelineKind
  eventAt: string
  recordedAt: string
  receivedAt: string
  author: AuthorRef
  sourceDevice: SourceDevice
  recordedOffline: boolean
  corrected: boolean
  divergentCorrection: boolean
  encounter?: {
    id: string
    reason: string | null
    status: string
    vet: AuthorRef
    measurements: TimelineMeasurement[]
    anamnesis: (AnamnesisDto & { previousVersions: VersionSnapshot[] }) | null
  }
  vaccination?: VaccinationDto & { previousVersions: VersionSnapshot[] }
  reproductiveEvent?: ReproductiveEventDto & { previousVersions: VersionSnapshot[] }
  feedingExecution?: FeedingExecutionDto & { foodName: string; plannedQuantity: number; unit: string; previousVersions: VersionSnapshot[] }
  feedingPlanVersion?: FeedingPlanVersionDto
  coatChange?: CoatHistoryDto
}

export type TipoSerie = 'WEIGHT' | 'TEMPERATURE' | 'BCS'

export interface PontoSerie {
  measurementId: string
  eventAt: string
  ageDays: number | null
  value: number
  method: string | null
  corrected: boolean
}

export interface FaixaSerie {
  fromAgeDays: number | null
  toAgeDays: number | null
  min: number | null
  max: number | null
  basis: 'BREED' | 'SPECIES' | 'BCS_SCALE'
  validated: boolean
}

export interface SeriesResponse {
  type: MeasurementType
  unit: string
  current: { value: number; eventAt: string; referenceStatus: string } | null
  points: PontoSerie[]
  referenceBand: FaixaSerie[]
}
