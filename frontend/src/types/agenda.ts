/** DTOs de agenda e plano alimentar usados pelo painel e pela agenda (contratos §7.4 a §7.6). */
import type { AddressRef, AnimalRef } from './api'

export type StatusAgendaVacina = 'OVERDUE' | 'DUE_SOON' | 'SCHEDULED'

export interface VaccineAgendaItem {
  animal: AnimalRef
  address: AddressRef
  vaccine: { id: string; name: string }
  doseLabel: string
  /** Data pura AAAA-MM-DD. */
  dueDate: string
  status: StatusAgendaVacina
  daysOverdue: number | null
  daysUntil: number | null
  lastVaccinationId: string
}

export interface ExpectedBirthItem {
  animal: AnimalRef
  address: AddressRef
  expectedBirthDate: string
  gestationDay: number
  gestationLengthDays: number
  status: 'BRED' | 'PREGNANT'
  sourceEventId: string
}

export interface PendingExecutionItem {
  animal: AnimalRef
  food: { id: string; name: string }
  scheduledAt: string
  state: 'PENDING' | 'LATE'
  lateMinutes: number | null
  planItemId: string
}

export interface AdherenceResponse {
  from: string
  to: string
  expected: number
  done: number
  partial: number
  notDone: number
  missing: number
  adherencePercent: number
  byAnimal?: { animal: AnimalRef; expected: number; executed: number; adherencePercent: number }[]
}

/** Filtros comuns das listas da agenda. */
export interface FiltroAgenda {
  addressId?: string
  speciesId?: string
}
