/** Painel "Hoje" (contratos §8.2 B1) e opções dos filtros Local e Espécie. */
import type { ExpectedBirthItem, PendingExecutionItem, VaccineAgendaItem } from './agenda'

export interface DashboardTodayResponse {
  /** Data local (America/Sao_Paulo), AAAA-MM-DD. */
  date: string
  lastSyncAt: string | null
  animals: { activeTotal: number; bySpecies: { speciesId: string; speciesCode: string; namePlural: string; count: number }[] }
  encounters: { week: number; today: number }
  alerts: { activeTotal: number; critical: number; warning: number; info: number }
  syncConflicts: { open: number }
  sanitaryAgenda: VaccineAgendaItem[]
  expectedBirths: ExpectedBirthItem[]
  feeding: { adherence7dPercent: number | null; pendingTodayCount: number; pendingToday: PendingExecutionItem[] }
}

/** Espécie do catálogo (`GET /catalogs`, §6.2 W3), só os campos usados nos filtros. */
export interface EspecieOpcao {
  id: string
  code: string
  name: string
  namePlural: string | null
  displayOrder: number
}

export interface FiltrosPainel {
  /** `addressId` ('' = todos os locais). */
  local: string
  /** `speciesId` ('' = todas as espécies). */
  especie: string
}
