/** Avaliação ambiental (contratos §7.7, correção R6 em §7.2) e itens do checklist (CatalogBundle §9.1). */
import type { AddressRef, Authorship } from './api'

export type NotaAmbiente = 'ADEQUATE' | 'PARTIAL' | 'INADEQUATE' | 'NOT_APPLICABLE'

export type ItemChecklistAmbiente = { id: string; code: string; groupLabel: string; label: string; critical: boolean; displayOrder: number }

export type ItemAvaliacaoRequest = { checklistItemId: string; rating: NotaAmbiente; note?: string }
export type EnvironmentAssessmentCreateRequest = {
  id?: string
  addressId: string
  eventAt: string
  recordedAt?: string
  overallNote?: string
  items: ItemAvaliacaoRequest[]
}
export type EnvironmentAssessmentCorrectionRequest = EnvironmentAssessmentCreateRequest & { correctionReason: string }

/** Alerta gerado pela avaliação (AMB-IDX-01, AMB-CRIT-01): só o necessário para exibir. */
export type AlertaAmbienteDto = {
  id: string
  ruleCode: string
  ruleDescription: string
  ruleValidated: boolean
  severity: 'INFO' | 'WARNING' | 'CRITICAL'
  state: string
  summary: string
}

export type EnvironmentAssessmentDto = {
  id: string
  address: AddressRef
  overallNote: string | null
  items: {
    checklistItem: { id: string; code: string; groupLabel: string; label: string; critical: boolean }
    rating: NotaAmbiente
    note: string | null
  }[]
  summary: { adequate: number; partial: number; inadequate: number; notApplicable: number }
  index: { score: number; band: string } | null
  alerts: AlertaAmbienteDto[]
  authorship: Authorship
  previousVersionId: string | null
  correctionReason: string | null
  corrected: boolean
}

/** Estado de edição de um item do formulário de avaliação. */
export type RespostaItemAmbiente = { rating: NotaAmbiente | null; note: string }
