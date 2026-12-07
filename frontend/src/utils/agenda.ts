import type { Severity } from '@/types/alerta'
import type { PendingExecutionItem, VaccineAgendaItem } from '@/types/agenda'
import { formatarAtraso } from '@/utils/formatacao'

/** Atrasada a partir de 15 dias é crítico (telas.md §3.4); abaixo disso, atenção. */
export const LIMITE_ATRASO_CRITICO = 15

export interface StatusExibido {
  texto: string
  severidade: Severity
}

/** Status de uma vacina da agenda: texto sempre presente, a cor só reforça. */
export function statusVacina(item: Pick<VaccineAgendaItem, 'status' | 'daysOverdue' | 'daysUntil'>): StatusExibido {
  if (item.status === 'OVERDUE') {
    const dias = item.daysOverdue ?? 0
    return { texto: formatarAtraso(dias), severidade: dias >= LIMITE_ATRASO_CRITICO ? 'CRITICAL' : 'WARNING' }
  }
  const dias = item.daysUntil
  if (dias === null || dias === undefined) return { texto: 'a vencer', severidade: 'INFO' }
  if (dias === 0) return { texto: 'vence hoje', severidade: 'INFO' }
  if (dias === 1) return { texto: 'vence amanhã', severidade: 'INFO' }
  return { texto: `em ${dias} dias`, severidade: 'INFO' }
}

/** Execução do plano alimentar: "pendente" (ainda não chegou) ou "atrasada 40 min" (atenção). */
export function statusExecucao(item: Pick<PendingExecutionItem, 'state' | 'lateMinutes'>): StatusExibido {
  if (item.state === 'LATE') {
    const m = item.lateMinutes
    return { texto: m === null || m === undefined ? 'atrasada' : `atrasada ${formatarDuracao(m)}`, severidade: 'WARNING' }
  }
  return { texto: 'pendente', severidade: 'INFO' }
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
