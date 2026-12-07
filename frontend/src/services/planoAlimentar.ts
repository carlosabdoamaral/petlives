/** Plano alimentar (contratos §7.6): F1 a F7 usados na ficha do animal. */
import { apiWeb } from './api'
import type { Page } from '@/types/api'
import type {
  AdherenceResponse,
  FeedingExecutionCorrectionRequest,
  FeedingExecutionCreateRequest,
  FeedingExecutionDto,
  FeedingOccurrence,
  FeedingPlanCreateRequest,
  FeedingPlanDto,
  FeedingPlanVersionInput,
} from '@/types/planoAlimentar'
import { comoLista } from '@/utils/lista'

const enc = encodeURIComponent

/** F2. */
export async function listarPlanosDoAnimal(animalId: string): Promise<FeedingPlanDto[]> {
  const r = await apiWeb.obter<Page<FeedingPlanDto> | FeedingPlanDto[]>(`/animals/${enc(animalId)}/feeding-plans`, { limit: 20 })
  return comoLista(r)
}

/** F1 (Veterinário): um plano ativo por animal (409 `feeding-plan-already-active`; use F4). */
export function criarPlano(corpo: FeedingPlanCreateRequest): Promise<FeedingPlanDto> {
  return apiWeb.criar<FeedingPlanDto>('/feeding-plans', corpo)
}

/** F4 (Veterinário): nova versão; `changeReason` é obrigatório. */
export function criarVersaoDoPlano(planoId: string, versao: FeedingPlanVersionInput): Promise<FeedingPlanDto> {
  return apiWeb.criar<FeedingPlanDto>(`/feeding-plans/${enc(planoId)}/versions`, versao)
}

/** F5: ocorrências previstas (padrão hoje). */
export async function listarOcorrencias(planoId: string, intervalo: { from?: string; to?: string } = {}): Promise<FeedingOccurrence[]> {
  const r = await apiWeb.obter<Page<FeedingOccurrence> | FeedingOccurrence[]>(`/feeding-plans/${enc(planoId)}/occurrences`, intervalo)
  return comoLista(r)
}

/** F6. */
export function marcarExecucao(corpo: FeedingExecutionCreateRequest): Promise<FeedingExecutionDto> {
  return apiWeb.criar<FeedingExecutionDto>('/feeding-executions', corpo)
}

/** R5 (VET, ADMIN e TUTOR nas próprias marcações): nova versão da execução com `correctionReason` (5 a 500). */
export function corrigirExecucao(id: string, corpo: FeedingExecutionCorrectionRequest): Promise<FeedingExecutionDto> {
  return apiWeb.criar<FeedingExecutionDto>(`/feeding-executions/${enc(id)}/corrections`, corpo)
}

export interface FiltroAderencia {
  /** Um animal (aba Plano alimentar) ou um local (agenda); o servidor aceita um dos dois. */
  animalId?: string
  addressId?: string
  from?: string
  to?: string
}

/** F7 (padrão últimos 7 dias). Única chamada de `/feeding/adherence` do portal. */
export function obterAderencia(filtros: FiltroAderencia = {}): Promise<AdherenceResponse> {
  return apiWeb.obter<AdherenceResponse>('/feeding/adherence', { animalId: filtros.animalId, addressId: filtros.addressId, from: filtros.from, to: filtros.to })
}
