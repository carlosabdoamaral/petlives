import { diasEntre } from './formatacao'

/** Máximo do contrato para `reports/summary` (§8.4: 366 dias). */
export const MAX_DIAS_RELATORIO = 366

/** Início do dia (00:00) em America/Sao_Paulo (UTC−3, sem horário de verão) como instante ISO em UTC. */
export function inicioDoDiaSp(data: string): string {
  return new Date(`${data}T00:00:00-03:00`).toISOString()
}
/** Fim do dia (23:59:59) em America/Sao_Paulo como instante ISO em UTC. */
export function fimDoDiaSp(data: string): string {
  return new Date(`${data}T23:59:59-03:00`).toISOString()
}

/** Valida o período (datas puras AAAA-MM-DD). Devolve a mensagem de erro ou string vazia. */
export function validarPeriodo(de: string, ate: string, maxDias = MAX_DIAS_RELATORIO): string {
  if (!de || !ate) return 'Informe o período inicial e final.'
  const dias = diasEntre(de, ate)
  if (Number.isNaN(dias)) return 'Período inválido.'
  if (dias < 0) return 'A data final precisa ser igual ou posterior à inicial.'
  if (dias + 1 > maxDias) return `O período pode ter no máximo ${maxDias} dias.`
  return ''
}
