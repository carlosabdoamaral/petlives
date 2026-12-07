/** Central de alertas (contratos §8.1, L2 a L6). */
import { apiWeb, paginadorDe, type PaginadorCursor } from '@/services/api'
import type { AlertDismissRequest, AlertDto, AlertResolveRequest, FiltroAlertas } from '@/types/alertaDto'

/** Lista paginada por cursor (L2). `filtros` é lido a cada carga; no painel o `limit` é 5 (§8.2). */
export function paginadorAlertas(filtros: () => FiltroAlertas): PaginadorCursor<AlertDto> {
  return paginadorDe<AlertDto>(apiWeb, '/alerts', () => ({ ...filtros() }))
}

/** L4: OPEN para ACKNOWLEDGED. */
export function reconhecerAlerta(id: string, baseVersion?: number): Promise<AlertDto> {
  return apiWeb.criar<AlertDto>(`/alerts/${encodeURIComponent(id)}/acknowledge`, baseVersion === undefined ? undefined : { baseVersion })
}

/** L5: OPEN ou ACKNOWLEDGED para RESOLVED, com observação opcional. */
export function resolverAlerta(id: string, nota?: string, baseVersion?: number): Promise<AlertDto> {
  const corpo: AlertResolveRequest = {}
  if (nota && nota.trim()) corpo.note = nota.trim()
  if (baseVersion !== undefined) corpo.baseVersion = baseVersion
  return apiWeb.criar<AlertDto>(`/alerts/${encodeURIComponent(id)}/resolve`, corpo)
}

/** L6: descarte com motivo do catálogo (`reasonCode`) e observação (obrigatória se o motivo exige). */
export function descartarAlerta(id: string, motivo: string, nota?: string, baseVersion?: number): Promise<AlertDto> {
  const corpo: AlertDismissRequest = { reasonCode: motivo }
  if (nota && nota.trim()) corpo.note = nota.trim()
  if (baseVersion !== undefined) corpo.baseVersion = baseVersion
  return apiWeb.criar<AlertDto>(`/alerts/${encodeURIComponent(id)}/dismiss`, corpo)
}
