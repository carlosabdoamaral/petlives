/**
 * Área do tutor (contratos §6.4 N1/N2, §7.3 H2, §7.4 V2, §7.6 F2/F5/F6/F8, §7.2 R5, §8.5 P3).
 * Só rotas liberadas ao perfil TUTOR (S-TUTOR no servidor). Não importa stores nem views.
 */
import { apiWeb } from './api'
import { carregarTodas } from './admin'
import type { Page } from '@/types/api'
import type {
  AnimalDetalheTutor,
  AnimalResumoTutor,
  ExecucaoAlimentarTutor,
  FeedingExecutionCorrectionRequest,
  FeedingExecutionCreateRequest,
  OcorrenciaAlimentar,
  PendenteAlimentar,
  PlanoAlimentarTutor,
  SeriePesoTutor,
  VacinacaoTutor,
} from '@/types/tutorArea'

/** O contrato não descreve o corpo de F2/F5/V2: aceita `Page<T>` ou lista simples. */
export function itensDe<T>(resposta: Page<T> | T[] | null | undefined): T[] {
  if (!resposta) return []
  return Array.isArray(resposta) ? resposta : (resposta.items ?? [])
}

export const tutorArea = {
  /** N1: os animais do tutor (S-TUTOR no servidor). */
  animais: () => carregarTodas<AnimalResumoTutor>((cursor) => apiWeb.listar<AnimalResumoTutor>('/animals', { limit: 100, cursor })),
  /** N2. */
  animal: (id: string) => apiWeb.obter<AnimalDetalheTutor>(`/animals/${encodeURIComponent(id)}`),
  /** V2: histórico de vacinação do animal. */
  async vacinacoes(animalId: string): Promise<VacinacaoTutor[]> {
    return itensDe(await apiWeb.obter<Page<VacinacaoTutor> | VacinacaoTutor[]>(`/animals/${encodeURIComponent(animalId)}/vaccinations`, { limit: 100 }))
  },
  /** F2: planos alimentares do animal (o vigente tem `status` ACTIVE). */
  async planos(animalId: string): Promise<PlanoAlimentarTutor[]> {
    return itensDe(await apiWeb.obter<Page<PlanoAlimentarTutor> | PlanoAlimentarTutor[]>(`/animals/${encodeURIComponent(animalId)}/feeding-plans`))
  },
  /** F5: ocorrências do plano entre `from` e `to` (padrão: hoje). */
  async ocorrencias(planoId: string, from?: string, to?: string): Promise<OcorrenciaAlimentar[]> {
    return itensDe(await apiWeb.obter<Page<OcorrenciaAlimentar> | OcorrenciaAlimentar[]>(`/feeding-plans/${encodeURIComponent(planoId)}/occurrences`, { from, to }))
  },
  /** F6: marca a execução (grava com `sourceDevice=TUTOR_PORTAL`). 409 `execution-already-recorded`. */
  marcarExecucao: (corpo: FeedingExecutionCreateRequest) => apiWeb.criar<ExecucaoAlimentarTutor>('/feeding-executions', corpo),
  /** R5: corrige execução marcada pelo próprio tutor (nova versão, motivo obrigatório). */
  corrigirExecucao: (id: string, corpo: FeedingExecutionCorrectionRequest) =>
    apiWeb.criar<ExecucaoAlimentarTutor>(`/feeding-executions/${encodeURIComponent(id)}/corrections`, corpo),
  /** F8: ocorrências de hoje ainda sem execução (todos os animais do tutor). */
  pendentes: (from?: string, to?: string) => carregarTodas<PendenteAlimentar>((cursor) => apiWeb.listar<PendenteAlimentar>('/feeding-executions/pending', { limit: 100, cursor, from, to })),
  /** H2: série de peso (o tutor não vê a faixa de referência na interface). */
  seriePeso: (animalId: string, from?: string, to?: string) => apiWeb.obter<SeriePesoTutor>(`/animals/${encodeURIComponent(animalId)}/series`, { type: 'WEIGHT', from, to }),
}
