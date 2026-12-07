/** Animais (contratos §6.4): lista, ficha, cadastro, identificadores e genealogia. */
import { apiWeb, paginadorDe, type PaginadorCursor } from './api'
import type { Page } from '@/types/api'
import type {
  AnimalCreateRequest,
  AnimalDetail,
  AnimalIdentifierCreateRequest,
  AnimalIdentifierDto,
  AnimalPatchRequest,
  AnimalSummary,
  GenealogyResponse,
  SituacaoAnimal,
} from '@/types/animal'

export interface FiltroAnimais {
  q?: string
  addressId?: string
  speciesId?: string
  status?: SituacaoAnimal
  sort?: 'name' | '-updatedAt'
}

/** N1: paginador de animais. `filtros` é lido a cada carga. */
export function paginadorAnimais(filtros: () => FiltroAnimais): PaginadorCursor<AnimalSummary> {
  return paginadorDe<AnimalSummary>(apiWeb, '/animals', () => ({ sort: 'name', ...filtros() }))
}

/** N1 com `q`: busca pontual (ex.: escolher genitor). */
export function buscarAnimais(q: string, extra: Omit<FiltroAnimais, 'q'> = {}): Promise<Page<AnimalSummary>> {
  return apiWeb.listar<AnimalSummary>('/animals', { limit: 10, sort: 'name', ...extra, q })
}

/** N2. */
export function obterAnimal(id: string): Promise<AnimalDetail> {
  return apiWeb.obter<AnimalDetail>(`/animals/${encodeURIComponent(id)}`)
}

/** N3. */
export function criarAnimal(corpo: AnimalCreateRequest): Promise<AnimalDetail> {
  return apiWeb.criar<AnimalDetail>('/animals', corpo)
}

/** N4: PATCH com só os campos alterados + `baseVersion` (ADR-009). */
export function atualizarAnimal(id: string, corpo: AnimalPatchRequest): Promise<AnimalDetail> {
  return apiWeb.atualizar<AnimalDetail>(`/animals/${encodeURIComponent(id)}`, corpo)
}

/** N7. */
export function adicionarIdentificador(animalId: string, corpo: AnimalIdentifierCreateRequest): Promise<AnimalIdentifierDto> {
  return apiWeb.criar<AnimalIdentifierDto>(`/animals/${encodeURIComponent(animalId)}/identifiers`, corpo)
}

/** N8 (Admin e Veterinário). */
export function atualizarIdentificador(
  animalId: string,
  identificadorId: string,
  corpo: { status: 'LOST' | 'REPLACED'; replacedById?: string },
): Promise<AnimalIdentifierDto> {
  return apiWeb.atualizar<AnimalIdentifierDto>(`/animals/${encodeURIComponent(animalId)}/identifiers/${encodeURIComponent(identificadorId)}`, corpo)
}

/** N10. */
export function obterGenealogia(animalId: string, profundidade = 3): Promise<GenealogyResponse> {
  return apiWeb.obter<GenealogyResponse>(`/animals/${encodeURIComponent(animalId)}/genealogy`, { depth: profundidade })
}
