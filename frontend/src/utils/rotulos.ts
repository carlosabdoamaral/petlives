import type { AuthorRef, SourceDevice } from '@/types/api'
import { formatarData, formatarDataHoraCurta, formatarNumero } from '@/utils/formatacao'

/** Nome do autor para exibição. Tutor chega sem nome (Observador) e aparece como "Tutor". */
export function nomeAutor(a: AuthorRef | null | undefined): string {
  if (!a) return '—'
  if (a.name) return a.name
  return a.profile === 'TUTOR' ? 'Tutor' : '—'
}

const ORIGEM: Record<SourceDevice, string> = {
  APP_ANDROID: 'App Android',
  APP_IOS: 'App iOS',
  WEB_PORTAL: 'Portal',
  TUTOR_PORTAL: 'Portal do tutor',
  SYSTEM: 'Sistema',
}
export const ORIGENS: readonly SourceDevice[] = ['APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM']

export function rotuloOrigem(d: SourceDevice | string | null | undefined): string {
  return (d && ORIGEM[d as SourceDevice]) || '—'
}
/** Origem resumida da lista de atendimentos: "App" ou "Portal". */
export function origemCurta(d: SourceDevice): 'App' | 'Portal' {
  return d === 'APP_ANDROID' || d === 'APP_IOS' ? 'App' : 'Portal'
}

const ENTIDADES: Record<string, string> = {
  animal: 'Animal',
  tutor: 'Tutor',
  animal_identifier: 'Identificador do animal',
  coat_history: 'Pelagem',
  encounter: 'Atendimento',
  measurement: 'Aferição',
  anamnesis: 'Anamnese',
  vaccination: 'Vacina',
  reproductive_event: 'Evento reprodutivo',
  feeding_plan: 'Plano alimentar',
  feeding_execution: 'Execução do plano',
  environment_assessment: 'Avaliação ambiental',
}
export const ENTIDADES_FILTRO: readonly string[] = ['animal', 'encounter', 'measurement', 'anamnesis', 'vaccination', 'reproductive_event', 'feeding_plan', 'feeding_execution', 'environment_assessment', 'tutor']

export function rotuloEntidade(e: string): string {
  return ENTIDADES[e] ?? e
}

/** Valor de um campo em conflito, legível: número em pt-BR, data, Sim/Não; objeto vira JSON curto. */
export function formatarValor(v: unknown): string {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'boolean') return v ? 'Sim' : 'Não'
  if (typeof v === 'number') return formatarNumero(v)
  if (typeof v === 'string') {
    if (/^\d{4}-\d{2}-\d{2}$/.test(v)) return formatarData(v)
    if (/^\d{4}-\d{2}-\d{2}T/.test(v)) return formatarDataHoraCurta(v)
    return v
  }
  try {
    return JSON.stringify(v)
  } catch {
    return String(v)
  }
}

/** "1 crítico", "2 críticos". */
export function resumoSeveridades(a: { critical: number; warning: number; info: number }): string {
  const partes: string[] = []
  partes.push(`${a.critical} ${a.critical === 1 ? 'crítico' : 'críticos'}`)
  partes.push(`${a.warning} atenção`)
  partes.push(`${a.info} ${a.info === 1 ? 'informativo' : 'informativos'}`)
  return partes.join(' · ')
}
