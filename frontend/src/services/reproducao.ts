/** Reprodução (contratos §7.5): Q1 registrar e Q2 consultar por animal. */
import { apiWeb } from './api'
import type { AnimalReproductionResponse, ReproductiveEventCreateRequest, ReproductiveEventDto } from '@/types/reproducao'

/** Q2: estado derivado + eventos. */
export function obterReproducao(animalId: string): Promise<AnimalReproductionResponse> {
  return apiWeb.obter<AnimalReproductionResponse>(`/animals/${encodeURIComponent(animalId)}/reproduction`)
}

/** Q1 (Veterinário). Parto com `offspring` cria os filhotes na mesma transação. */
export function registrarEventoReprodutivo(corpo: ReproductiveEventCreateRequest): Promise<ReproductiveEventDto> {
  return apiWeb.criar<ReproductiveEventDto>('/reproductive-events', corpo)
}
