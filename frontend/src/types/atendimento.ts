/** Atendimentos (contratos §7.1). `GET /encounters` (E1) devolve `Page<EncounterDto>`. */
import type { AddressRef, AnimalRef, AuthorRef, Authorship } from './api'
import type { AlertDto } from './alertaDto'

export interface MedicaoResumo {
  id: string
  type: string
  numericValue: number | null
  unit: string
  referenceStatus: 'BELOW' | 'WITHIN' | 'ABOVE' | 'NO_REFERENCE' | 'NOT_COMPARABLE'
  corrected: boolean
  divergentCorrection: boolean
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
  /** Versões vigentes (o portal só lê `corrected` e `divergentCorrection` na lista). */
  measurements?: MedicaoResumo[]
  alerts?: AlertDto[]
  version: number
}

export interface FiltroAtendimentos {
  addressId?: string
  speciesId?: string
  hasAlerts?: boolean
  from?: string
  to?: string
}
