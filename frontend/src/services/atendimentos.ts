/** Atendimentos (contratos §7.1, E1). */
import { apiWeb, paginadorDe, type PaginadorCursor } from '@/services/api'
import type { EncounterDto, FiltroAtendimentos } from '@/types/atendimento'

/** E1 em ordem `-startedAt` (mais recentes primeiro). `hasAlerts` só é enviado quando verdadeiro. */
export function paginadorAtendimentos(filtros: () => FiltroAtendimentos): PaginadorCursor<EncounterDto> {
  return paginadorDe<EncounterDto>(apiWeb, '/encounters', () => {
    const { hasAlerts, ...resto } = filtros()
    return { sort: '-startedAt', ...resto, ...(hasAlerts ? { hasAlerts: true } : {}) }
  })
}
