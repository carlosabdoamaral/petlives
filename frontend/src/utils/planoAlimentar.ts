/** Plano alimentar (contratos §7.6): textos das ocorrências e formulário de versão. Puro. */
import type { FeedingGoal, FeedingOccurrence, FeedingPlanVersionInput, UnidadeAlimento } from '@/types/planoAlimentar'
import { formatarHora, formatarNumero, lerDecimal, hoje } from './formatacao'
import { nomeDoAutor } from './afericao'
import { TOLERANCIA_ATRASO_MIN } from './agenda'

export const ROTULO_OBJETIVO: Record<FeedingGoal, string> = {
  MAINTENANCE: 'Manutenção',
  WEIGHT_GAIN: 'Ganho de peso',
  WEIGHT_LOSS: 'Perda de peso',
  RECOVERY: 'Recuperação',
  GROWTH: 'Crescimento',
  GESTATION_LACTATION: 'Gestação e lactação',
  OTHER: 'Outro',
}

/** "Ração terapêutica · 12:00". */
export function rotuloOcorrencia(o: Pick<FeedingOccurrence, 'food' | 'scheduledAt'>): string {
  return `${o.food.name} · ${formatarHora(o.scheduledAt)}`
}

/**
 * Estado em texto (nunca só cor): "feito 12:04 por Rafael (tutor)", "pendente", "atrasada 40 min",
 * "parcial: 200 de 320 g", "não feito: animal sem apetite".
 */
export function textoOcorrencia(o: FeedingOccurrence): string {
  const ex = o.execution
  const quem = ex ? nomeDoAutor(ex.authorship.author) : ''
  switch (o.state) {
    case 'DONE':
      return ex ? `feito ${formatarHora(ex.authorship.eventAt)} por ${quem}` : 'feito'
    case 'PARTIAL':
      return ex ? `parcial: ${formatarNumero(ex.actualQuantity)} de ${formatarNumero(o.plannedQuantity)} ${o.unit}, por ${quem}` : 'parcial'
    case 'NOT_DONE':
      return ex ? `não feito${ex.notDoneReason ? `: ${ex.notDoneReason}` : ''}, por ${quem}` : 'não feito'
    case 'LATE':
      if (o.lateMinutes !== null && o.lateMinutes < TOLERANCIA_ATRASO_MIN) return 'pendente' // tolerância de 60 min (REV-14)
      return o.lateMinutes !== null ? `atrasada ${formatarAtrasoMinutos(o.lateMinutes)}` : 'atrasada'
    default:
      return 'pendente'
  }
}

/** 40 -> "40 min"; 130 -> "2 h 10 min". */
export function formatarAtrasoMinutos(min: number): string {
  if (min < 60) return `${min} min`
  const h = Math.floor(min / 60)
  const r = min % 60
  return r === 0 ? `${h} h` : `${h} h ${r} min`
}

export const ocorrenciaAberta = (o: FeedingOccurrence): boolean => o.execution === null && (o.state === 'PENDING' || o.state === 'LATE')

/** "07:00, 19:30" ou "7h, 19h" -> ["07:00","19:30"]; nulo se algum horário for inválido ou vazio. */
export function lerHorarios(texto: string): string[] | null {
  const partes = texto.split(/[,;\s]+/).map((p) => p.trim()).filter(Boolean)
  if (partes.length === 0) return null
  const saida: string[] = []
  for (const p of partes) {
    const m = /^(\d{1,2})(?::(\d{2})|h(\d{2})?)$/.exec(p)
    if (!m) return null
    const h = Number(m[1])
    const min = Number(m[2] ?? m[3] ?? '0')
    if (h > 23 || min > 59) return null
    saida.push(`${String(h).padStart(2, '0')}:${String(min).padStart(2, '0')}`)
  }
  return saida
}

export interface ItemForm {
  foodId: string
  quantidade: string
  unidade: UnidadeAlimento
  horarios: string
  notas: string
}

export interface FormVersao {
  validFrom: string
  goal: FeedingGoal
  instructions: string
  changeReason: string
  itens: ItemForm[]
}

export const itemVazio = (): ItemForm => ({ foodId: '', quantidade: '', unidade: 'g', horarios: '', notas: '' })
export const formVersaoVazio = (): FormVersao => ({ validFrom: hoje(), goal: 'MAINTENANCE', instructions: '', changeReason: '', itens: [itemVazio()] })

/** Erros por chave (`validFrom`, `changeReason`, `itens`, `item.0.foodId`...). `exigeMotivo` é verdadeiro em F4 (nova versão). */
export function errosDaVersao(f: FormVersao, exigeMotivo: boolean): Record<string, string> {
  const e: Record<string, string> = {}
  if (!f.validFrom) e.validFrom = 'Informe o início da vigência.'
  if (exigeMotivo && f.changeReason.trim() === '') e.changeReason = 'Informe o motivo da nova versão.'
  if (f.itens.length === 0) e.itens = 'Inclua ao menos um item.'
  f.itens.forEach((i, n) => {
    if (!i.foodId) e[`item.${n}.foodId`] = 'Escolha o alimento.'
    const q = lerDecimal(i.quantidade)
    if (q === null || q <= 0) e[`item.${n}.quantidade`] = 'Informe uma quantidade maior que zero.'
    if (lerHorarios(i.horarios) === null) e[`item.${n}.horarios`] = 'Informe os horários, por exemplo 07:00, 19:00.'
  })
  return e
}

/** Corpo da versão (F1 e F4). Assume `errosDaVersao` vazio. */
export function corpoDaVersao(f: FormVersao, prescribedAt: string, id?: string): FeedingPlanVersionInput {
  return {
    id,
    validFrom: f.validFrom,
    goal: f.goal,
    instructions: f.instructions.trim() || undefined,
    prescribedAt,
    changeReason: f.changeReason.trim() || undefined,
    items: f.itens.map((i) => ({
      foodId: i.foodId,
      quantity: lerDecimal(i.quantidade) as number,
      unit: i.unidade,
      scheduleTimes: lerHorarios(i.horarios) as string[],
      notes: i.notas.trim() || undefined,
    })),
  }
}
