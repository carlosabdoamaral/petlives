/**
 * Catálogos administrativos (contratos §5.3 K1 a K6, §5.4 K7/K8, §6.2 W3/W4). Não importa stores nem views.
 * ADMIN usa `/api/admin/v1`; VET lê o pacote W3 (`/api/web/v1/catalogs`, só linhas ativas) e sugere por W4.
 */
import { apiAdmin, apiWeb, type PaginadorCursor } from './api'
import { paginadorDe } from './api'
import { carregarTodas } from './admin'
import { buscarCatalogos } from './catalogos'
import type { ParametrosLista } from '@/types/api'
import type {
  CatalogSuggestionCreateRequest,
  CatalogSuggestionDto,
  CatalogSuggestionReviewRequest,
  FiltrosCatalogo,
  ItemCatalogo,
  NomeCatalogoApi,
  PacoteCatalogos,
  ResultadoEdicaoCatalogo,
  StatusSugestao,
} from '@/types/admin'

const rota = (catalogo: string, id?: string): string => `/catalogs/${catalogo}${id ? `/${encodeURIComponent(id)}` : ''}`

export const catalogosAdmin = {
  /** K1. `includeRetired=true` traz as versões retiradas. */
  paginador(catalogo: NomeCatalogoApi, filtros: () => FiltrosCatalogo): PaginadorCursor<ItemCatalogo> {
    return paginadorDe<ItemCatalogo>(apiAdmin, rota(catalogo), () => filtros() as ParametrosLista)
  },
  /** K2. */
  obter: (catalogo: NomeCatalogoApi, id: string) => apiAdmin.obter<ItemCatalogo>(rota(catalogo, id)),
  /** K3: `validated=false` sempre na criação (o servidor define). */
  criar: (catalogo: NomeCatalogoApi, corpo: Record<string, unknown>) => apiAdmin.criar<ItemCatalogo>(rota(catalogo), corpo),
  /**
   * K4: catálogo versionado cria nova linha `ruleVersion + 1` e devolve 201; os demais alteram no lugar (200).
   * `versionado` vem de `data/catalogos.ts`; `criouVersao` indica qual caso ocorreu.
   */
  async atualizar(catalogo: NomeCatalogoApi, id: string, corpo: Record<string, unknown>, versionado: boolean): Promise<ResultadoEdicaoCatalogo> {
    const item = await apiAdmin.atualizar<ItemCatalogo>(rota(catalogo, id), corpo)
    return { item, criouVersao: versionado }
  },
  /** K5: `active=false` (+ `retiredAt`); nunca apaga. */
  inativar: (catalogo: NomeCatalogoApi, id: string) => apiAdmin.excluir(rota(catalogo, id)),
  /** K6: registra a validação da equipe veterinária. */
  validar: (catalogo: NomeCatalogoApi, id: string) => apiAdmin.criar<ItemCatalogo>(`${rota(catalogo, id)}/validate`),
  /**
   * Histórico de versões de um item versionado. Não há rota dedicada: K1 com `includeRetired=true` e `q=<code>`,
   * filtrando pelo `code` exato no cliente (lacuna de contrato registrada no relatório).
   */
  async historicoDeVersoes(catalogo: NomeCatalogoApi, code: string): Promise<ItemCatalogo[]> {
    const todas = await carregarTodas<ItemCatalogo>((cursor) => apiAdmin.listar<ItemCatalogo>(rota(catalogo), { limit: 100, cursor, q: code, includeRetired: true }))
    return todas.filter((i) => i.code === code)
  },
}

export const sugestoes = {
  /** K7 (ADMIN). */
  paginador(filtros: () => { status?: StatusSugestao; catalog?: string }): PaginadorCursor<CatalogSuggestionDto> {
    return paginadorDe<CatalogSuggestionDto>(apiAdmin, '/catalog-suggestions', () => filtros() as ParametrosLista)
  },
  /** K8 (ADMIN): aceitar aplica o `payload`; `reviewNote` obrigatório ao rejeitar. 422 `suggestion-already-reviewed`. */
  revisar: (id: string, corpo: CatalogSuggestionReviewRequest) => apiAdmin.criar<CatalogSuggestionDto>(`/catalog-suggestions/${encodeURIComponent(id)}/review`, corpo),
  /** W4 (VET). */
  criar: (corpo: CatalogSuggestionCreateRequest) => apiWeb.criar<CatalogSuggestionDto>('/catalog-suggestions', corpo),
}

/** W3: pacote de catálogos (só linhas ativas) para leitura do VET e catálogos somente leitura da semente. */
export function lerPacoteCatalogos(): Promise<PacoteCatalogos> {
  return buscarCatalogos<PacoteCatalogos>()
}
