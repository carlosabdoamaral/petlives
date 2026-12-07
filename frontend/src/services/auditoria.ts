/** Auditoria (contratos §5.5 L1, só ADMIN). Não importa stores nem views. */
import { apiAdmin, type PaginadorCursor } from './api'
import { paginadorDe } from './paginacao'
import type { ParametrosLista } from '@/types/api'
import type { AuditLogEntryDto, FiltrosAuditoria } from '@/types/admin'

export const auditoria = {
  /** L1: mais recentes primeiro (`sort=-occurredAt`). */
  paginador(filtros: () => FiltrosAuditoria): PaginadorCursor<AuditLogEntryDto> {
    return paginadorDe<AuditLogEntryDto>(apiAdmin, '/audit-log', () => ({ sort: '-occurredAt', ...filtros() }) as ParametrosLista)
  },
}
