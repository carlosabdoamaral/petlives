import type { Severity } from '@/types/alerta'
import type { PendingExecutionItem, VaccineAgendaItem } from '@/types/agenda'
import { formatarAtraso } from '@/utils/formatacao'

/** Atraso acima do qual a VAC-AGENDA-03 (WARNING) orienta o veterinário a avaliar o esquema. */
export const DIAS_ATRASO_ORIENTACAO = 30

/** Tolerância antes de rotular a execução do plano como "atrasada" (REV-14). */
export const TOLERANCIA_ATRASO_MIN = 60
/** Até aqui o atraso da execução é informativo; depois, atenção (VET-19, REV-14). */
export const LIMITE_ATRASO_ATENCAO_MIN = 24 * 60

export interface StatusExibido {
  texto: string
  severidade: Severity
  /** Orientação de apoio (VAC-AGENDA-03). A decisão é sempre do veterinário. */
  apoio?: string
}

/**
 * Status de uma vacina da agenda: texto sempre presente, a cor só reforça. A severidade segue a regra do banco
 * (VAC-AGENDA-01 INFO, 02 e 03 WARNING): atrasada é atenção, nunca crítica (VET-15, REV-10). O texto relativo vem
 * de `daysOverdue`/`daysUntil` da API (calculados na consulta), nunca de um `summary` gravado.
 */
export function statusVacina(item: Pick<VaccineAgendaItem, 'status' | 'daysOverdue' | 'daysUntil'>): StatusExibido {
  if (item.status === 'OVERDUE') {
    const dias = item.daysOverdue ?? 0
    const status: StatusExibido = { texto: formatarAtraso(dias), severidade: 'WARNING' }
    if (dias > DIAS_ATRASO_ORIENTACAO) status.apoio = 'Atraso acima de 30 dias: em séries de filhotes, avalie reiniciar o esquema.'
    return status
  }
  const dias = item.daysUntil
  if (dias === null || dias === undefined) return { texto: 'a vencer', severidade: 'INFO' }
  if (dias === 0) return { texto: 'vence hoje', severidade: 'INFO' }
  if (dias === 1) return { texto: 'vence amanhã', severidade: 'INFO' }
  return { texto: `em ${dias} dias`, severidade: 'INFO' }
}

/**
 * Execução do plano alimentar: "pendente" (ainda não chegou ou dentro da tolerância de 60 min), "atrasada 2 h"
 * (informativa até 24 h; atenção depois, REV-14).
 */
export function statusExecucao(item: Pick<PendingExecutionItem, 'state' | 'lateMinutes'>): StatusExibido {
  if (item.state !== 'LATE') return { texto: 'pendente', severidade: 'INFO' }
  const m = item.lateMinutes
  if (m === null || m === undefined) return { texto: 'atrasada', severidade: 'INFO' }
  if (m < TOLERANCIA_ATRASO_MIN) return { texto: 'pendente', severidade: 'INFO' }
  return { texto: `atrasada ${formatarDuracao(m)}`, severidade: m >= LIMITE_ATRASO_ATENCAO_MIN ? 'WARNING' : 'INFO' }
}

/** 40 -> "40 min"; 125 -> "2 h 5 min"; 120 -> "2 h". */
export function formatarDuracao(minutos: number): string {
  if (minutos < 60) return `${minutos} min`
  const h = Math.floor(minutos / 60)
  const m = minutos % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** Soma dias a uma data pura (AAAA-MM-DD) sem passar pelo fuso local. */
export function somarDias(data: string, dias: number): string {
  const [a, m, d] = data.split('-').map(Number)
  const t = new Date(Date.UTC(a, m - 1, d + dias))
  return `${t.getUTCFullYear()}-${String(t.getUTCMonth() + 1).padStart(2, '0')}-${String(t.getUTCDate()).padStart(2, '0')}`
}
