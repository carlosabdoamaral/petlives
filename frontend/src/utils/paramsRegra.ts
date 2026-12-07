import type { TipoRegra } from '@/types/admin'

/**
 * Vocabulário fechado de `alert_rule.params` (modelo-dados.md §3.4, definido pela semente clínica).
 * O servidor recusa chave desconhecida (400); aqui a validação antecipa o erro e alimenta o editor em JSON.
 */
export const CHAVES_PARAMS: Record<TipoRegra, readonly string[]> = {
  RANGE: [
    'operator', 'threshold', 'above', 'below', 'comparison', 'ageGroups', 'temperatureRoutes', 'breedFlag', 'excludeSpecies', 'scaleCode',
    'useMeanOfReadings', 'discardFirstReading', 'downgradeToOnContext', 'priority', 'kind', 'window', 'all', 'anyOf', 'anyItemCodes', 'value',
  ],
  TREND: ['windowDays', 'compareTo', 'minMeasurements', 'sameMethodOnly', 'excludeMethods', 'excludeAgeGroups', 'excludeDaysAfterParturition', 'lossPercent', 'below'],
  SCHEDULE: ['event', 'daysBeforeSource', 'defaultDaysBefore', 'daysAfter', 'daysAfterSource', 'hoursAfterScheduled'],
}

export const OPERADORES = ['>', '>=', '<', '<='] as const
export const COMPARACOES = ['ABOVE_REFERENCE', 'BELOW_REFERENCE'] as const
export const GRUPOS_ETARIOS = ['NEONATE', 'YOUNG', 'ADULT'] as const
export const VIAS_TEMPERATURA = ['RECTAL', 'CLOACAL'] as const
export const EVENTOS_AGENDA = ['VACCINE_NEXT_DOSE_DUE', 'EXPECTED_PARTURITION', 'FEEDING_OCCURRENCE'] as const
export const CONTEXTOS_AFERICAO = ['REST', 'POST_EXERCISE', 'RESTRAINT_STRESS', 'HOT_ENVIRONMENT', 'POST_TRANSPORT'] as const
export const KINDS_RANGE = ['COMPOSITE', 'CATEGORICAL'] as const
const SEVERIDADES = ['INFO', 'WARNING', 'CRITICAL']

export type ErroParams = { chave: string; mensagem: string }
export type Params = Record<string, unknown>

const ehObjeto = (v: unknown): v is Params => v !== null && typeof v === 'object' && !Array.isArray(v)
const ehNumero = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v)
const ehInteiroPositivo = (v: unknown): boolean => ehNumero(v) && Number.isInteger(v) && v >= 1
const ehListaDe = (v: unknown, validos: readonly string[]): boolean => Array.isArray(v) && v.every((x) => typeof x === 'string' && validos.includes(x))

/** Lê o texto do editor JSON. Devolve o objeto ou a mensagem de erro em pt-BR. */
export function lerParamsJson(texto: string): { valor: Params } | { erro: string } {
  if (texto.trim() === '') return { erro: 'Informe os parâmetros em JSON (use {} para nenhum).' }
  try {
    const v: unknown = JSON.parse(texto)
    if (!ehObjeto(v)) return { erro: 'Os parâmetros precisam ser um objeto JSON, por exemplo {"operator": ">", "threshold": 39.5}.' }
    return { valor: v }
  } catch {
    return { erro: 'JSON inválido. Confira vírgulas, aspas e chaves.' }
  }
}

/** Texto do editor a partir do objeto (2 espaços). */
export function paramsParaJson(params: Params): string {
  return JSON.stringify(params, null, 2)
}

/** O tipo/`kind` tem formulário amigável? Composições e categóricas só no editor JSON. */
export function temFormularioAmigavel(tipo: TipoRegra, params: Params): boolean {
  return !(tipo === 'RANGE' && typeof params.kind === 'string')
}

/**
 * Valida `params` contra o vocabulário fechado do tipo. Devolve a lista de problemas (vazia = válido).
 * Regras: chaves conhecidas; tipos dos valores; combinação mínima por tipo.
 */
export function validarParams(tipo: TipoRegra, params: unknown): ErroParams[] {
  if (!ehObjeto(params)) return [{ chave: '', mensagem: 'Os parâmetros precisam ser um objeto.' }]
  const erros: ErroParams[] = []
  const permitidas = CHAVES_PARAMS[tipo]
  for (const chave of Object.keys(params)) {
    if (!permitidas.includes(chave)) erros.push({ chave, mensagem: `Chave "${chave}" não existe no vocabulário de regras do tipo ${tipo}.` })
  }

  const p = params
  const checar = (cond: boolean, chave: string, mensagem: string): void => {
    if (!cond) erros.push({ chave, mensagem })
  }
  // A semente grava chaves opcionais ausentes como `null`: valem como ausentes.
  const tem = (k: string): boolean => p[k] !== undefined && p[k] !== null

  if (tipo === 'RANGE') {
    if (tem('ageGroups')) checar(ehListaDe(p.ageGroups, GRUPOS_ETARIOS), 'ageGroups', 'Use NEONATE, YOUNG e/ou ADULT.')
    if (tem('temperatureRoutes')) checar(ehListaDe(p.temperatureRoutes, VIAS_TEMPERATURA), 'temperatureRoutes', 'Use RECTAL e/ou CLOACAL.')
    if (tem('priority')) checar(p.priority === 'HIGH', 'priority', 'A prioridade aceita só o valor HIGH.')
    if (tem('breedFlag')) checar(p.breedFlag === 'brachycephalic', 'breedFlag', 'O marcador de raça aceita só "brachycephalic".')
    if (tem('downgradeToOnContext')) {
      const d = p.downgradeToOnContext
      checar(ehObjeto(d) && typeof d.severity === 'string' && SEVERIDADES.includes(d.severity) && ehListaDe(d.contexts, CONTEXTOS_AFERICAO), 'downgradeToOnContext', 'Informe { "severity": INFO|WARNING|CRITICAL, "contexts": [...] } com contextos válidos.')
    }
    for (const k of ['threshold', 'above', 'below'] as const) if (tem(k)) checar(ehNumero(p[k]), k, 'Informe um número.')
    if (tem('operator')) checar(typeof p.operator === 'string' && (OPERADORES as readonly string[]).includes(p.operator), 'operator', 'Use >, >=, < ou <=.')
    if (tem('comparison')) checar(typeof p.comparison === 'string' && (COMPARACOES as readonly string[]).includes(p.comparison), 'comparison', 'Use ABOVE_REFERENCE ou BELOW_REFERENCE.')

    if (tem('kind')) {
      checar(typeof p.kind === 'string' && (KINDS_RANGE as readonly string[]).includes(p.kind), 'kind', 'Use COMPOSITE ou CATEGORICAL.')
      if (p.kind === 'COMPOSITE') {
        const indice = tem('operator') && tem('threshold')
        if (!indice) {
          checar(p.window === 'SAME_ATTENDANCE', 'window', 'Composição usa window = SAME_ATTENDANCE.')
          const itens = p.all
          checar(
            Array.isArray(itens) && itens.length > 0 && itens.every((i) => ehObjeto(i) && typeof i.quantity === 'string' && typeof i.operator === 'string' && (OPERADORES as readonly string[]).includes(i.operator) && ehNumero(i.threshold)),
            'all',
            'Informe a lista "all" com { quantity, operator, threshold } em cada item.',
          )
        }
      } else if (p.kind === 'CATEGORICAL') {
        const porCampo = Array.isArray(p.anyOf) && p.anyOf.length > 0 && p.anyOf.every((i) => ehObjeto(i) && typeof i.field === 'string' && Array.isArray(i.values))
        const porItens = Array.isArray(p.anyItemCodes) && p.anyItemCodes.length > 0 && typeof p.value === 'string'
        checar(porCampo || porItens, 'anyOf', 'Informe "anyOf" ([{ field, values }]) ou "anyItemCodes" com "value".')
      }
    } else {
      const numerica = tem('operator') && tem('threshold')
      const porReferencia = tem('comparison')
      checar(numerica || porReferencia, 'operator', 'Informe operador e limiar (operator + threshold) ou a comparação com a faixa de referência (comparison).')
    }
  }

  if (tipo === 'TREND') {
    checar(ehInteiroPositivo(p.windowDays), 'windowDays', 'Informe a janela em dias (inteiro maior que zero).')
    if (tem('minMeasurements')) checar(ehInteiroPositivo(p.minMeasurements), 'minMeasurements', 'Informe um inteiro maior que zero.')
    if (tem('compareTo')) checar(p.compareTo === 'MAX_WEIGHT_IN_WINDOW', 'compareTo', 'Use MAX_WEIGHT_IN_WINDOW.')
    if (tem('lossPercent')) checar(ehNumero(p.lossPercent) && p.lossPercent > 0, 'lossPercent', 'Informe um percentual maior que zero.')
    if (tem('below')) checar(ehNumero(p.below), 'below', 'Informe um número.')
    checar(tem('lossPercent') || tem('below'), 'lossPercent', 'Informe o percentual de perda (lossPercent) ou o limite (below).')
    if (tem('excludeAgeGroups')) checar(ehListaDe(p.excludeAgeGroups, GRUPOS_ETARIOS), 'excludeAgeGroups', 'Use NEONATE, YOUNG e/ou ADULT.')
    if (tem('excludeMethods')) checar(Array.isArray(p.excludeMethods) && p.excludeMethods.every((x) => typeof x === 'string'), 'excludeMethods', 'Informe uma lista de métodos.')
    if (tem('sameMethodOnly')) checar(typeof p.sameMethodOnly === 'boolean', 'sameMethodOnly', 'Use verdadeiro ou falso.')
    if (tem('excludeDaysAfterParturition')) checar(ehNumero(p.excludeDaysAfterParturition) && p.excludeDaysAfterParturition >= 0, 'excludeDaysAfterParturition', 'Informe dias (zero ou mais).')
  }

  if (tipo === 'SCHEDULE') {
    checar(typeof p.event === 'string' && (EVENTOS_AGENDA as readonly string[]).includes(p.event), 'event', 'Use VACCINE_NEXT_DOSE_DUE, EXPECTED_PARTURITION ou FEEDING_OCCURRENCE.')
    for (const k of ['defaultDaysBefore', 'daysAfter', 'hoursAfterScheduled'] as const) if (tem(k)) checar(ehNumero(p[k]) && p[k] >= 0, k, 'Informe um número (zero ou mais).')
    for (const k of ['daysBeforeSource', 'daysAfterSource'] as const) if (tem(k)) checar(typeof p[k] === 'string' && p[k] !== '', k, 'Informe o nome da origem do valor.')
    checar(tem('daysBeforeSource') || tem('defaultDaysBefore') || tem('daysAfter') || tem('daysAfterSource') || tem('hoursAfterScheduled'), 'event', 'Informe a antecedência ou o atraso que dispara a regra.')
  }

  return erros
}
