import { erroMotivoCorrecao } from './correcao'
import { agruparVersoes } from './versoes'
import type { EnvironmentAssessmentDto, ItemAvaliacaoRequest, ItemChecklistAmbiente, NotaAmbiente, RespostaItemAmbiente } from '@/types/ambiente'

/** Itens avaliados mínimos para o índice ser calculado (VET-21). */
export const MINIMO_ITENS_INDICE = 8

export type GrupoChecklist = { rotulo: string; itens: ItemChecklistAmbiente[] }
export type RespostasAmbiente = Record<string, RespostaItemAmbiente>

/** Agrupa os itens por `groupLabel`, mantendo a ordem de `displayOrder`. */
export function agruparChecklist(itens: ItemChecklistAmbiente[]): GrupoChecklist[] {
  const ordenados = [...itens].sort((a, b) => a.displayOrder - b.displayOrder)
  const grupos: GrupoChecklist[] = []
  for (const item of ordenados) {
    let g = grupos.find((x) => x.rotulo === item.groupLabel)
    if (!g) {
      g = { rotulo: item.groupLabel, itens: [] }
      grupos.push(g)
    }
    g.itens.push(item)
  }
  return grupos
}

export function respostasVazias(itens: ItemChecklistAmbiente[]): RespostasAmbiente {
  return Object.fromEntries(itens.map((i) => [i.id, { rating: null, note: '' }]))
}

/** Respostas a partir de uma avaliação existente (base de uma correção). */
export function respostasDe(avaliacao: EnvironmentAssessmentDto, itens: ItemChecklistAmbiente[]): RespostasAmbiente {
  const r = respostasVazias(itens)
  for (const i of avaliacao.items) r[i.checklistItem.id] = { rating: i.rating, note: i.note ?? '' }
  return r
}

export function contarAvaliados(respostas: RespostasAmbiente): number {
  return Object.values(respostas).filter((r) => r.rating !== null && r.rating !== 'NOT_APPLICABLE').length
}

/** Itens enviados: só os que têm nota. */
export function montarItens(respostas: RespostasAmbiente): ItemAvaliacaoRequest[] {
  const itens: ItemAvaliacaoRequest[] = []
  for (const [checklistItemId, r] of Object.entries(respostas)) {
    if (r.rating === null) continue
    const note = r.note.trim()
    itens.push({ checklistItemId, rating: r.rating as NotaAmbiente, ...(note ? { note } : {}) })
  }
  return itens
}

export type ErrosAvaliacao = { geral?: string; itens: Record<string, string>; motivo?: string }

/** Confere o formulário antes de enviar. O servidor revalida. */
export function validarAvaliacao(respostas: RespostasAmbiente, motivo: string | null): ErrosAvaliacao {
  const erros: ErrosAvaliacao = { itens: {} }
  if (montarItens(respostas).length === 0) erros.geral = 'Avalie pelo menos um item do checklist.'
  for (const [id, r] of Object.entries(respostas)) {
    if (r.note.length > 500) erros.itens[id] = 'A observação passa de 500 caracteres.'
  }
  if (motivo !== null) {
    const erro = erroMotivoCorrecao(motivo)
    if (erro) erros.motivo = erro
  }
  return erros
}

export const temErros = (e: ErrosAvaliacao): boolean => Boolean(e.geral) || Boolean(e.motivo) || Object.keys(e.itens).length > 0

const ROTULO_FAIXA: Record<string, string> = { GOOD: 'Bom', REGULAR: 'Regular', CRITICAL: 'Crítico', BOM: 'Bom', CRITICO: 'Crítico', CRÍTICO: 'Crítico' }
/** Faixa do índice (≥ 80 Bom, 50 a 79 Regular, < 50 Crítico) em pt-BR; o texto desconhecido volta como veio. */
export function rotuloFaixa(faixa: string, pontuacao: number): string {
  const conhecido = ROTULO_FAIXA[faixa.toUpperCase()]
  if (conhecido) return conhecido
  return pontuacao >= 80 ? 'Bom' : pontuacao >= 50 ? 'Regular' : 'Crítico'
}

/** Diferença do índice em relação à avaliação anterior (`null` se uma delas não tem índice). */
export function variacaoIndice(atual: EnvironmentAssessmentDto, anterior: EnvironmentAssessmentDto | undefined): number | null {
  if (!anterior || !atual.index || !anterior.index) return null
  return Math.round((atual.index.score - anterior.index.score) * 10) / 10
}

/**
 * Avaliação vigente mais recente de um endereço. O contrato (M2) não documenta a ordem da lista:
 * descarta as versões substituídas e escolhe a de `eventAt` mais recente.
 */
export function avaliacaoMaisRecente(itens: EnvironmentAssessmentDto[]): EnvironmentAssessmentDto | null {
  let melhor: EnvironmentAssessmentDto | null = null
  for (const { vigente } of agruparVersoes(itens)) {
    if (!melhor || Date.parse(vigente.authorship.eventAt) > Date.parse(melhor.authorship.eventAt)) melhor = vigente
  }
  return melhor
}
