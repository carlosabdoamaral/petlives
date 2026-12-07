import type { Severity } from '@/types/alerta'

/** Fuso de referência do produto (contratos §1.1): "hoje", "semana" e "dia" são calculados nele. */
export const FUSO = 'America/Sao_Paulo'
const LOCALE = 'pt-BR'

const ehDataPura = (s: string): boolean => /^\d{4}-\d{2}-\d{2}$/.test(s)

/** Partes (ano, mês, dia, hora, minuto) de um instante no fuso de São Paulo. */
function partes(d: Date): { ano: number; mes: number; dia: number; hora: number; minuto: number } {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: FUSO, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
  const m: Record<string, number> = {}
  for (const p of f.formatToParts(d)) if (p.type !== 'literal') m[p.type] = Number(p.value)
  return { ano: m.year, mes: m.month, dia: m.day, hora: m.hour, minuto: m.minute }
}

const dois = (n: number): string => String(n).padStart(2, '0')

/**
 * Normaliza data pura ("2026-09-30") ou instante ISO ("2026-09-30T11:52:00Z") para as partes de calendário.
 * Data pura NUNCA passa por `new Date()` (deslocaria um dia no fuso -03:00).
 */
function partesDe(valor: string | Date): { ano: number; mes: number; dia: number; hora: number | null; minuto: number | null } | null {
  if (typeof valor === 'string' && ehDataPura(valor)) {
    const [ano, mes, dia] = valor.split('-').map(Number)
    return { ano, mes, dia, hora: null, minuto: null }
  }
  const d = valor instanceof Date ? valor : new Date(valor)
  if (Number.isNaN(d.getTime())) return null
  return partes(d)
}

/** Número em pt-BR (vírgula decimal, ponto de milhar). `casas` fixa as casas decimais; sem ele usa até 2. */
export function formatarNumero(n: number | null | undefined, casas?: number): string {
  if (n === null || n === undefined || Number.isNaN(n)) return '—'
  return new Intl.NumberFormat(LOCALE, casas === undefined ? { maximumFractionDigits: 2 } : { minimumFractionDigits: casas, maximumFractionDigits: casas }).format(n)
}

/** Valor com unidade separada por espaço: "32,4 kg", "39,8 °C". */
export function formatarMedida(n: number | null | undefined, unidade: string, casas?: number): string {
  if (n === null || n === undefined || Number.isNaN(n)) return '—'
  return `${formatarNumero(n, casas)} ${unidade}`
}

/** Lê número digitado com vírgula ou ponto ("39,8" ou "39.8"). Vazio ou inválido vira null. */
export function lerDecimal(texto: string): number | null {
  const t = texto.trim().replace(/\s/g, '')
  if (t === '') return null
  const normal = t.includes(',') ? t.replace(/\./g, '').replace(',', '.') : t
  if (!/^-?\d+(\.\d+)?$/.test(normal)) return null
  return Number(normal)
}

/** "30/09/2026" a partir de data pura ou instante ISO (instante no fuso de São Paulo). */
export function formatarData(valor: string | Date | null | undefined): string {
  if (!valor) return '—'
  const p = partesDe(valor)
  return p ? `${dois(p.dia)}/${dois(p.mes)}/${p.ano}` : '—'
}

/** "30/09" (sem ano), para listas densas. */
export function formatarDataCurta(valor: string | Date | null | undefined): string {
  if (!valor) return '—'
  const p = partesDe(valor)
  return p ? `${dois(p.dia)}/${dois(p.mes)}` : '—'
}

/** "09:14" no fuso de São Paulo. Data pura não tem hora ("—"). */
export function formatarHora(valor: string | Date | null | undefined): string {
  if (!valor) return '—'
  const p = partesDe(valor)
  return p && p.hora !== null && p.minuto !== null ? `${dois(p.hora)}:${dois(p.minuto)}` : '—'
}

/** "30/09/2026 09:14". */
export function formatarDataHora(valor: string | Date | null | undefined): string {
  if (!valor) return '—'
  const p = partesDe(valor)
  if (!p) return '—'
  const data = `${dois(p.dia)}/${dois(p.mes)}/${p.ano}`
  return p.hora === null ? data : `${data} ${dois(p.hora!)}:${dois(p.minuto!)}`
}

/** "30/09 08:52", para linha de autoria. */
export function formatarDataHoraCurta(valor: string | Date | null | undefined): string {
  if (!valor) return '—'
  const p = partesDe(valor)
  if (!p) return '—'
  const data = `${dois(p.dia)}/${dois(p.mes)}`
  return p.hora === null ? data : `${data} ${dois(p.hora!)}:${dois(p.minuto!)}`
}

/** "Quarta-feira, 30 de setembro" (subtítulo do painel). */
export function formatarDataExtensa(valor: string | Date): string {
  const p = partesDe(valor)
  if (!p) return '—'
  // Meio-dia UTC do dia de calendário: o fuso não muda o dia.
  const ref = new Date(Date.UTC(p.ano, p.mes - 1, p.dia, 12))
  const t = new Intl.DateTimeFormat(LOCALE, { timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long' }).format(ref)
  return t.charAt(0).toUpperCase() + t.slice(1)
}

/** Data de hoje (AAAA-MM-DD) no fuso de São Paulo. */
export function hoje(agora: Date = new Date()): string {
  const p = partes(agora)
  return `${p.ano}-${dois(p.mes)}-${dois(p.dia)}`
}

/** Dias de calendário de `de` até `ate` (positivo = `ate` é depois). Aceita data pura ou instante (no fuso de SP). */
export function diasEntre(de: string | Date, ate: string | Date): number {
  const a = partesDe(de)
  const b = partesDe(ate)
  if (!a || !b) return NaN
  const ua = Date.UTC(a.ano, a.mes - 1, a.dia)
  const ub = Date.UTC(b.ano, b.mes - 1, b.dia)
  return Math.round((ub - ua) / 86_400_000)
}

/** Dias de `hoje` até a data alvo (negativo = passou). */
export function diasAte(alvo: string | Date, agora: Date = new Date()): number {
  return diasEntre(hoje(agora), alvo)
}

/** "em 18 dias", "amanhã", "hoje", "há 3 dias". */
export function formatarRelativo(alvo: string | Date, agora: Date = new Date()): string {
  const d = diasAte(alvo, agora)
  if (Number.isNaN(d)) return '—'
  if (d === 0) return 'hoje'
  if (d === 1) return 'amanhã'
  if (d === -1) return 'ontem'
  return d > 0 ? `em ${d} dias` : `há ${-d} dias`
}

/** "Atrasada 18 d". */
export function formatarAtraso(dias: number): string {
  return `Atrasada ${dias} d`
}

export interface PrazoClassificado {
  texto: string
  /** Severidade visual do status; null = em dia/sem destaque. A cor sempre vem com o texto. */
  severidade: Severity | null
  dias: number
}

/**
 * Status de prazo de vacina/agenda (telas.md §3.4 e §3.12):
 * atrasada ≥ 15 d crítico, atrasada < 15 d atenção, a vencer informativo ("em 18 dias"), hoje informativo.
 */
export function classificarPrazo(alvo: string | Date, agora: Date = new Date()): PrazoClassificado {
  const d = diasAte(alvo, agora)
  if (d < 0) {
    const atraso = -d
    return { texto: formatarAtraso(atraso), severidade: atraso >= 15 ? 'CRITICAL' : 'WARNING', dias: d }
  }
  return { texto: d === 0 ? 'Vence hoje' : formatarRelativo(alvo, agora), severidade: 'INFO', dias: d }
}

const plural = (n: number, um: string, varios: string): string => `${n} ${n === 1 ? um : varios}`

/** Idade a partir de meses: "4 anos e 6 meses", "1 ano", "8 meses", "menos de 1 mês". */
export function formatarIdade(meses: number | null | undefined): string {
  if (meses === null || meses === undefined || Number.isNaN(meses) || meses < 0) return '—'
  const m = Math.floor(meses)
  if (m === 0) return 'menos de 1 mês'
  const anos = Math.floor(m / 12)
  const resto = m % 12
  if (anos === 0) return plural(resto, 'mês', 'meses')
  if (resto === 0) return plural(anos, 'ano', 'anos')
  return `${plural(anos, 'ano', 'anos')} e ${plural(resto, 'mês', 'meses')}`
}

/** Idade curta de lista: "4 anos" ("~4 anos" se estimada); abaixo de 1 ano usa meses. */
export function formatarIdadeCurta(meses: number | null | undefined, estimada = false): string {
  if (meses === null || meses === undefined || Number.isNaN(meses) || meses < 0) return '—'
  const m = Math.floor(meses)
  const base = m < 12 ? (m === 0 ? 'menos de 1 mês' : plural(m, 'mês', 'meses')) : plural(Math.floor(m / 12), 'ano', 'anos')
  return estimada ? `~${base}` : base
}

/** Meses completos entre a data de nascimento e hoje. */
export function idadeEmMeses(nascimento: string, agora: Date = new Date()): number | null {
  const n = partesDe(nascimento)
  const h = partesDe(hoje(agora))
  if (!n || !h) return null
  let m = (h.ano - n.ano) * 12 + (h.mes - n.mes)
  if (h.dia < n.dia) m -= 1
  return Math.max(m, 0)
}

const TITULOS = new Set(['dr', 'dra', 'dr.', 'dra.', 'sr', 'sra', 'sr.', 'sra.', 'prof', 'prof.', 'profa', 'profa.'])
const PARTICULAS = new Set(['de', 'da', 'do', 'das', 'dos', 'e'])

/** Iniciais para avatar: "Dra. Helena Bortolini" vira "HB". Sem nome vira "?". */
export function iniciais(nome: string | null | undefined): string {
  const palavras = (nome ?? '')
    .trim()
    .split(/\s+/)
    .filter((p) => p && !TITULOS.has(p.toLowerCase()) && !PARTICULAS.has(p.toLowerCase()))
  if (palavras.length === 0) return '?'
  if (palavras.length === 1) return palavras[0].slice(0, 2).toUpperCase()
  return (palavras[0][0] + palavras[palavras.length - 1][0]).toUpperCase()
}

/** "1 animal", "3 animais". */
export function pluralizar(n: number, singular: string, plur: string): string {
  return plural(n, singular, plur)
}
