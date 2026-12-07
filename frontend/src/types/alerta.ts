/** Enums de alerta (contratos §3 `AlertDto`). */
export type Severity = 'INFO' | 'WARNING' | 'CRITICAL'
export type AlertState = 'OPEN' | 'ACKNOWLEDGED' | 'RESOLVED' | 'DISMISSED'
export type AlertType = 'RANGE' | 'TREND' | 'SCHEDULE'

export const SEVERIDADES: readonly Severity[] = ['CRITICAL', 'WARNING', 'INFO']
export const ESTADOS_ALERTA: readonly AlertState[] = ['OPEN', 'ACKNOWLEDGED', 'RESOLVED', 'DISMISSED']

/** Ordem de exibição: maior severidade primeiro. */
export const PESO_SEVERIDADE: Record<Severity, number> = { CRITICAL: 3, WARNING: 2, INFO: 1 }

/** Estados do indicador de sincronização (telas.md §1.2). */
export type EstadoSincronizacao = 'offline' | 'sincronizando' | 'sincronizado' | 'conflito'
