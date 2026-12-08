/** Conflitos de sincronização (contratos §8.3, S1 a S3). */
import { apiWeb, paginadorDe, type PaginadorCursor } from '@/services/api'
import type { FiltroConflitos, SyncConflictDto, SyncConflictResolveRequest } from '@/types/conflito'

/** S1: ordem do servidor `(entity, entityId, detectedAt)`, para agrupar campos do mesmo registro. */
export function paginadorConflitos(filtros: () => FiltroConflitos): PaginadorCursor<SyncConflictDto> {
  return paginadorDe<SyncConflictDto>(apiWeb, '/sync-conflicts', () => ({ ...filtros() }))
}

/** S3. Já resolvido devolve 409 `conflict-already-resolved`. */
export function resolverConflito(id: string, corpo: SyncConflictResolveRequest): Promise<SyncConflictDto> {
  return apiWeb.criar<SyncConflictDto>(`/sync-conflicts/${encodeURIComponent(id)}/resolve`, corpo)
}
