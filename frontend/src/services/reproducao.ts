/** Reprodução (contratos §7.5): Q1 registrar e Q2 consultar por animal. */
import { apiWeb } from './api'
import type { AnimalReproductionResponse, ReproductiveEventCorrectionRequest, ReproductiveEventCreateRequest, ReproductiveEventDto } from '@/types/reproducao'

/** Q2: estado derivado + eventos. */
export function obterReproducao(animalId: string): Promise<AnimalReproductionResponse> {
  return apiWeb.obter<AnimalReproductionResponse>(`/animals/${encodeURIComponent(animalId)}/reproduction`)
}

/** Q1 (Veterinário). Parto com `offspring` cria os filhotes na mesma transação. */
export function registrarEventoReprodutivo(corpo: ReproductiveEventCreateRequest): Promise<ReproductiveEventDto> {
  return apiWeb.criar<ReproductiveEventDto>('/reproductive-events', corpo)
}

/** R4 (VET e ADMIN): nova versão do evento (sem `offspring`) com `correctionReason`; a original fica preservada. */
export function corrigirEventoReprodutivo(id: string, corpo: ReproductiveEventCorrectionRequest): Promise<ReproductiveEventDto> {
  return apiWeb.criar<ReproductiveEventDto>(`/reproductive-events/${encodeURIComponent(id)}/corrections`, corpo)
}
