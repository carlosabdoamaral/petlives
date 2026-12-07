import type { EstadoOcorrencia, FeedingExecutionCorrectionRequest, FeedingExecutionCreateRequest, OcorrenciaAlimentar, PendenteAlimentar, StatusExecucao, VacinacaoTutor } from '@/types/tutorArea'

export const MOTIVO_CORRECAO_MIN = 5
export const MOTIVO_CORRECAO_MAX = 500

export const ROTULO_ESTADO_OCORRENCIA: Record<EstadoOcorrencia, string> = {
  PENDING: 'Ainda não chegou a hora',
  LATE: 'Atrasada',
  DONE: 'Feita',
  PARTIAL: 'Feita em parte',
  NOT_DONE: 'Não feita',
}
export const ROTULO_STATUS_EXECUCAO: Record<StatusExecucao, string> = { DONE: 'Feito', PARTIAL: 'Em parte', NOT_DONE: 'Não feito' }

/** Próxima dose entre as vacinações: a data mais próxima (atrasada vem primeiro). `hoje` em AAAA-MM-DD. */
export function proximaVacina(vacinacoes: VacinacaoTutor[]): { nome: string; data: string } | null {
  const futuras = vacinacoes.filter((v) => v.nextDoseDueDate).sort((a, b) => String(a.nextDoseDueDate).localeCompare(String(b.nextDoseDueDate)))
  // Uma dose já seguida por outra aplicação da mesma vacina deixa de ser "próxima".
  for (const v of futuras) {
    const seguida = vacinacoes.some((o) => o.vaccine.id === v.vaccine.id && o.authorship.eventAt > v.authorship.eventAt)
    if (!seguida) return { nome: v.vaccine.name, data: String(v.nextDoseDueDate) }
  }
  return null
}

/** Quantos itens do dia: feitos (DONE e PARTIAL) de todos. */
export function resumoDoDia(ocorrencias: OcorrenciaAlimentar[]): { feitas: number; total: number } {
  return { feitas: ocorrencias.filter((o) => o.state === 'DONE' || o.state === 'PARTIAL').length, total: ocorrencias.length }
}

/** Pendentes e atrasadas por animal (F8). */
export function pendentesPorAnimal(pendentes: PendenteAlimentar[]): Record<string, { pendentes: number; atrasadas: number }> {
  const r: Record<string, { pendentes: number; atrasadas: number }> = {}
  for (const p of pendentes) {
    const x = (r[p.animal.id] ??= { pendentes: 0, atrasadas: 0 })
    if (p.state === 'LATE') x.atrasadas++
    else x.pendentes++
  }
  return r
}

export type FormExecucao = { status: StatusExecucao | ''; quantidade: string; motivoNaoFeito: string; motivoCorrecao: string }
export type ErrosExecucao = Partial<Record<'status' | 'quantidade' | 'motivoNaoFeito' | 'motivoCorrecao', string>>

export const formExecucaoVazio = (status: StatusExecucao | '' = ''): FormExecucao => ({ status, quantidade: '', motivoNaoFeito: '', motivoCorrecao: '' })

/** `PARTIAL` exige quantidade; `NOT_DONE` exige o motivo (F6); correção exige motivo de 5 a 500 caracteres (R5). */
export function validarExecucao(f: FormExecucao, correcao: boolean, lerNumero: (t: string) => number | null): ErrosExecucao {
  const e: ErrosExecucao = {}
  if (!f.status) e.status = 'Escolha como foi a refeição.'
  if (f.status === 'PARTIAL') {
    const q = lerNumero(f.quantidade)
    if (q === null || q <= 0) e.quantidade = 'Informe quanto o animal comeu.'
  }
  if (f.status === 'NOT_DONE' && !f.motivoNaoFeito.trim()) e.motivoNaoFeito = 'Conte por que não foi feita.'
  if (correcao) {
    const m = f.motivoCorrecao.trim()
    if (m.length < MOTIVO_CORRECAO_MIN) e.motivoCorrecao = `Explique a correção (mínimo ${MOTIVO_CORRECAO_MIN} caracteres).`
    else if (m.length > MOTIVO_CORRECAO_MAX) e.motivoCorrecao = `O motivo passa de ${MOTIVO_CORRECAO_MAX} caracteres.`
  }
  return e
}

/** Corpo do F6 (marcar) a partir da ocorrência e do formulário já validado. */
export function montarExecucao(o: OcorrenciaAlimentar, f: FormExecucao, id: string, agora: Date, lerNumero: (t: string) => number | null): FeedingExecutionCreateRequest {
  const status = f.status as StatusExecucao
  return {
    id,
    planItemId: o.planItemId,
    scheduledAt: o.scheduledAt,
    status,
    ...(status === 'PARTIAL' ? { actualQuantity: lerNumero(f.quantidade) ?? undefined } : {}),
    ...(status === 'NOT_DONE' ? { notDoneReason: f.motivoNaoFeito.trim() } : {}),
    eventAt: agora.toISOString(),
  }
}

/** Corpo do R5 (corrigir a própria marcação). */
export function montarCorrecao(o: OcorrenciaAlimentar, f: FormExecucao, id: string, agora: Date, lerNumero: (t: string) => number | null): FeedingExecutionCorrectionRequest {
  return { ...montarExecucao(o, f, id, agora, lerNumero), correctionReason: f.motivoCorrecao.trim() }
}

/** O tutor só corrige o que ele mesmo marcou (R5): a origem da execução é o portal do tutor. */
export function ehMarcacaoDoTutor(o: OcorrenciaAlimentar): boolean {
  return o.execution !== null && o.execution.authorship.sourceDevice === 'TUTOR_PORTAL'
}
