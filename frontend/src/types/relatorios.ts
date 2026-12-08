/** Relatórios e exportação (contratos §8.4). */
import type { AuthorRef } from './api'
import type { Severity } from './alerta'

export type EscopoRelatorio = 'ANIMAL' | 'ADDRESS' | 'COMPANY'
export type TipoExportacao = 'MEASUREMENTS' | 'VACCINATIONS' | 'REPRODUCTIVE_EVENTS' | 'FEEDING_EXECUTIONS' | 'ALERTS'

export type ParametrosRelatorio = {
  scope: EscopoRelatorio
  id: string
  from: string
  to: string
  speciesId?: string
}

export type SerieRelatorio = {
  type: string
  unit: string
  current: { value: number; eventAt: string; referenceStatus: string } | null
  points: { measurementId: string; eventAt: string; ageDays: number | null; value: number; method: string | null; corrected: boolean }[]
}

export type ReportSummaryResponse = {
  scope: string
  id: string
  label: string
  from: string
  to: string
  animals: { total: number; bySpecies: { speciesCode: string; namePlural: string; count: number }[] }
  encounters: { total: number; byVet: { vet: AuthorRef; count: number }[] }
  measurements: { type: string; count: number; outOfRange: number; mean: number | null; min: number | null; max: number | null; unit: string }[]
  alerts: {
    total: number
    bySeverity: Record<Severity, number>
    byState: Record<string, number>
    byRule: { ruleCode: string; count: number; dismissed: number }[]
  }
  vaccinations: { applied: number; overdueAtEnd: number }
  reproduction: { births: number; offspringAlive: number; pregnanciesActiveAtEnd: number }
  feeding: { adherencePercent: number | null }
  environment: { assessments: number; lastAssessmentAt: string | null } | null
  weightSeries?: SerieRelatorio
}

export type ParametrosExportacao = {
  kind: TipoExportacao
  from: string
  to: string
  addressId?: string
  animalId?: string
}

/** Campos de N1 usados para escolher o animal do relatório. */
export type AnimalParaRelatorio = { id: string; name: string; species: { id: string; name: string }; address: { id: string; name: string } }
