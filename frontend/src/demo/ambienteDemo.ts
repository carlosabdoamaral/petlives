/** Avaliação ambiental (M1, R6): índice (VET-21) e alertas AMB-IDX-01 / AMB-CRIT-01 a partir do checklist da semente. */
import type { AlertDto } from '@/types/alertaDto'
import type { EnvironmentAssessmentDto, NotaAmbiente } from '@/types/ambiente'
import type { SourceDevice } from '@/types/api'
import type { Banco } from './banco'
import { criarCatalogoLeitura, FAIXAS_INDICE_AMBIENTE, MINIMO_ITENS_INDICE } from './catalogo'
import { autoria, enderecoRef, type Linha } from './refs'
import { arredondar, iso } from './util'

let checklist: Linha[] | null = null
export const itensChecklist = (): Linha[] => (checklist ??= criarCatalogoLeitura().environmentChecklistItems)

const PONTOS: Record<NotaAmbiente, number | null> = { ADEQUATE: 2, PARTIAL: 1, INADEQUATE: 0, NOT_APPLICABLE: null }
const CODIGOS_CRITICOS = ['WATER_QUALITY', 'WATER_AVAILABILITY', 'SICK_ISOLATION', 'CARCASS_DISPOSAL']

export interface PedidoAvaliacao {
  id: string
  addressId: string
  userId: string | null
  eventAt: string
  agora: Date
  overallNote?: string | null
  items: { checklistItemId: string; rating: NotaAmbiente; note?: string }[]
  previousVersionId?: string | null
  correctionReason?: string | null
  origem?: SourceDevice
  novoId: () => string
}

export function registrarAvaliacao(b: Banco, p: PedidoAvaliacao): EnvironmentAssessmentDto {
  const catalogo = itensChecklist()
  const itens = p.items
    .map((i) => ({ i, c: catalogo.find((x) => x.id === i.checklistItemId) }))
    .filter((x): x is { i: PedidoAvaliacao['items'][number]; c: Linha } => !!x.c)
    .map(({ i, c }) => ({
      checklistItem: { id: c.id, code: c.code, groupLabel: String(c.groupLabel), label: String(c.label), critical: !!c.critical },
      rating: i.rating,
      note: i.note?.trim() ? i.note.trim() : null,
    }))
  const resumo = { adequate: 0, partial: 0, inadequate: 0, notApplicable: 0 }
  let soma = 0
  let avaliados = 0
  for (const it of itens) {
    if (it.rating === 'ADEQUATE') resumo.adequate++
    else if (it.rating === 'PARTIAL') resumo.partial++
    else if (it.rating === 'INADEQUATE') resumo.inadequate++
    else resumo.notApplicable++
    const pts = PONTOS[it.rating]
    if (pts !== null) {
      soma += pts
      avaliados++
    }
  }
  let indice: EnvironmentAssessmentDto['index'] = null
  if (avaliados >= MINIMO_ITENS_INDICE) {
    const score = arredondar((100 * soma) / (2 * avaliados), 0)
    const faixa = [...FAIXAS_INDICE_AMBIENTE].sort((x, y) => y.min - x.min).find((f) => score >= f.min)
    indice = { score, band: faixa?.label ?? 'Crítico' }
  }
  const au = autoria(b, p.userId, p.eventAt, { recordedAt: p.agora, origem: p.origem })
  const dto: EnvironmentAssessmentDto = {
    id: p.id,
    address: enderecoRef(b, p.addressId),
    overallNote: p.overallNote?.trim() ? p.overallNote.trim() : null,
    items: itens,
    summary: resumo,
    index: indice,
    alerts: [],
    authorship: au,
    previousVersionId: p.previousVersionId ?? null,
    correctionReason: p.correctionReason ?? null,
    corrected: false,
  }
  if (p.previousVersionId) {
    const ant = b.assessments.find((x) => x.id === p.previousVersionId)
    if (ant) {
      ant.corrected = true
      for (const al of b.alerts) {
        if (al.environmentAssessmentId === ant.id && (al.state === 'OPEN' || al.state === 'ACKNOWLEDGED')) {
          al.state = 'RESOLVED'
          al.resolved = { by: null, at: iso(p.agora), note: 'Resolvido pelo sistema: a avaliação foi corrigida.' }
          al.version++
        }
      }
    }
  }
  const regras = b.catalogo.alertRules as Linha[]
  const novo = (codigo: string, resumoAlerta: string, valor: number | null): void => {
    const r = regras.find((x) => x.code === codigo)
    if (!r) return
    const al: AlertDto = {
      id: p.novoId(),
      ruleCode: r.code,
      ruleVersion: Number(r.ruleVersion ?? 1),
      ruleDescription: String(r.description ?? r.name),
      ruleValidated: !!r.validated,
      type: 'RANGE',
      severity: r.severity as AlertDto['severity'],
      state: 'OPEN',
      animal: null,
      address: enderecoRef(b, p.addressId),
      environmentAssessmentId: p.id,
      encounterId: null,
      downgraded: false,
      summary: resumoAlerta,
      measurementId: null,
      measurementType: null,
      observedValue: valor,
      unit: null,
      context: {},
      triggeredAt: iso(p.agora),
      acknowledged: null,
      resolved: null,
      dismissed: null,
      version: 1,
    }
    dto.alerts.push(al)
    b.alerts.push(al)
  }
  if (indice && indice.score < 50) novo('AMB-IDX-01', `índice ambiental ${indice.score} (${indice.band})`, indice.score)
  const criticos = itens.filter((i) => i.rating === 'INADEQUATE' && CODIGOS_CRITICOS.includes(i.checklistItem.code))
  if (criticos.length) novo('AMB-CRIT-01', `item crítico inadequado: ${criticos.map((c) => c.checklistItem.label.split('(')[0].trim().toLowerCase()).join(', ')}`, null)
  b.assessments.push(dto)
  return dto
}
