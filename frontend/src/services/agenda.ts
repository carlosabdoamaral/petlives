/** Agenda: vacinas (V4), partos previstos (Q3), execuções pendentes (F8) e aderência (F7). Contratos §7.4 a §7.6. */
import { apiWeb, paginadorDe, type PaginadorCursor } from '@/services/api'
import type { AdherenceResponse, ExpectedBirthItem, FiltroAgenda, PendingExecutionItem, StatusAgendaVacina, VaccineAgendaItem } from '@/types/agenda'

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

/** F7: aderência do período (padrão: últimos 7 dias), com `byAnimal`. */
export function obterAderencia(filtros: { addressId?: string; from?: string; to?: string } = {}): Promise<AdherenceResponse> {
  return apiWeb.obter<AdherenceResponse>('/feeding/adherence', { addressId: filtros.addressId, from: filtros.from, to: filtros.to })
}
