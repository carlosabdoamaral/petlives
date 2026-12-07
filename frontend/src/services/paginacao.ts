/** Paginador por cursor que tolera página malformada (sem `items`): a tela mostra lista vazia em vez de quebrar. */
import { type ClienteApi, LIMITE_PADRAO, PaginadorCursor } from './api'
import type { Page, ParametrosLista } from '@/types/api'

export function paginadorDe<T>(cliente: ClienteApi, caminho: string, filtros: () => ParametrosLista = () => ({})): PaginadorCursor<T> {
  return new PaginadorCursor<T>(async (cursor) => {
    const p = await cliente.listar<T>(caminho, { limit: LIMITE_PADRAO, ...filtros(), cursor })
    const itens = Array.isArray(p?.items) ? p.items : []
    return { items: itens, nextCursor: p?.nextCursor ?? null, totalCount: typeof p?.totalCount === 'number' ? p.totalCount : itens.length } satisfies Page<T>
  })
}
