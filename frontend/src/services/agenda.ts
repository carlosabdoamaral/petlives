/** Agenda: vacinas (V4), partos previstos (Q3) e execuções pendentes (F8). A aderência (F7) vive em `planoAlimentar.ts`. Contratos §7.4 a §7.6. */
import { apiWeb, paginadorDe, type PaginadorCursor } from '@/services/api'
import type { ExpectedBirthItem, FiltroAgenda, PendingExecutionItem, StatusAgendaVacina, VaccineAgendaItem } from '@/types/agenda'

/** V4 com `status` fixo (OVERDUE ou DUE_SOON). `horizonDays` define até quando vale "a vencer". */
export function paginadorVacinas(status: StatusAgendaVacina, filtros: () => FiltroAgenda & { horizonDays?: number }): PaginadorCursor<VaccineAgendaItem> {
  return paginadorDe<VaccineAgendaItem>(apiWeb, '/vaccinations/agenda', () => ({ status, ...filtros() }))
}

/** Q3: partos previstos nos próximos `horizonDays` (padrão do servidor: 60). */
export function paginadorPartos(filtros: () => FiltroAgenda & { horizonDays?: number }): PaginadorCursor<ExpectedBirthItem> {
  return paginadorDe<ExpectedBirthItem>(apiWeb, '/reproductive-events/expected-births', () => ({ ...filtros() }))
}

/** F8: ocorrências do período ainda sem execução (PENDING ou LATE). `from` e `to` em AAAA-MM-DD, no máximo 7 dias. */
export function paginadorExecucoesPendentes(filtros: () => FiltroAgenda & { from?: string; to?: string }): PaginadorCursor<PendingExecutionItem> {
  return paginadorDe<PendingExecutionItem>(apiWeb, '/feeding-executions/pending', () => ({ ...filtros() }))
}
