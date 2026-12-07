/** Avaliação ambiental (contratos §7.7 M1 a M3 e correção R6 em §7.2). Não importa stores nem views. */
import { apiWeb, type PaginadorCursor } from './api'
import { paginadorDe } from './api'
import type { ParametrosLista } from '@/types/api'
import type { EnvironmentAssessmentCorrectionRequest, EnvironmentAssessmentCreateRequest, EnvironmentAssessmentDto } from '@/types/ambiente'

export const ambiente = {
  /** M1 (VET). O ADMIN recebe 403 `admin-cannot-record-clinical`. */
  criar: (corpo: EnvironmentAssessmentCreateRequest) => apiWeb.criar<EnvironmentAssessmentDto>('/environment-assessments', corpo),
  /** M2: histórico do endereço. */
  paginador(addressId: string): PaginadorCursor<EnvironmentAssessmentDto> {
    return paginadorDe<EnvironmentAssessmentDto>(apiWeb, '/environment-assessments', () => ({ addressId }) as ParametrosLista)
  },
  /** M2 (primeira página, até 50 itens): base da avaliação mais recente de um endereço. */
  recentes: (addressId: string) => apiWeb.listar<EnvironmentAssessmentDto>('/environment-assessments', { addressId, limit: 50 }),
  /** M3. */
  obter: (id: string) => apiWeb.obter<EnvironmentAssessmentDto>(`/environment-assessments/${encodeURIComponent(id)}`),
  /** R6 (VET e ADMIN): nova versão com `correctionReason` (5 a 500 caracteres). */
  corrigir: (id: string, corpo: EnvironmentAssessmentCorrectionRequest) =>
    apiWeb.criar<EnvironmentAssessmentDto>(`/environment-assessments/${encodeURIComponent(id)}/corrections`, corpo),
}
