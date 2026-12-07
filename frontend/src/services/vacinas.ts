/** Vacinação (contratos §7.4): V1 registrar e V2 listar por animal. A próxima dose é calculada pela API. */
import { apiWeb } from './api'
import type { Page } from '@/types/api'
import type { VaccinationCorrectionRequest, VaccinationCreateRequest, VaccinationDto } from '@/types/vacinas'
import { comoLista } from '@/utils/lista'

/** V2. */
export async function listarVacinasDoAnimal(animalId: string): Promise<VaccinationDto[]> {
  const r = await apiWeb.obter<Page<VaccinationDto> | VaccinationDto[]>(`/animals/${encodeURIComponent(animalId)}/vaccinations`, { limit: 100 })
  return comoLista(r)
}

/** V1 (Veterinário). */
export function registrarVacinacao(corpo: VaccinationCreateRequest): Promise<VaccinationDto> {
  return apiWeb.criar<VaccinationDto>('/vaccinations', corpo)
}

/** R3 (VET e ADMIN): nova versão da vacinação com `correctionReason`; a original fica preservada. */
export function corrigirVacinacao(id: string, corpo: VaccinationCorrectionRequest): Promise<VaccinationDto> {
  return apiWeb.criar<VaccinationDto>(`/vaccinations/${encodeURIComponent(id)}/corrections`, corpo)
}
