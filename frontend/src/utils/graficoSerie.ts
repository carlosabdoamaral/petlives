/**
 * Matemática do gráfico de evolução (SVG feito à mão, sem biblioteca): escalas, ticks, faixa de referência e
 * caminho da linha. Puro e sem medir DOM (o SVG usa `viewBox` fixo), então roda igual no jsdom.
 */
import type { FaixaSerie, PontoSerie, TipoSerie } from '@/types/clinico'
import { diasEntre, formatarData } from './formatacao'

export type PeriodoGrafico = '6m' | '1a' | 'tudo'

export interface Margens {
  topo: number
  direita: number
  base: number
  esquerda: number
}

export interface EntradaGrafico {
  pontos: PontoSerie[]
  faixas: FaixaSerie[]
  tipo: TipoSerie
  periodo: PeriodoGrafico
  largura: number
  altura: number
  margens?: Margens
}

export interface PontoPlotado {
  id: string
  x: number
  y: number
  valor: number
  corrigido: boolean
  ultimo: boolean
  /** Texto acessível ("30/09/2026: 32,4 kg, valor corrigido"). */
  rotulo: string
}

export interface TickEixo {
  pos: number
  rotulo: string
}

export interface RetanguloFaixa {
  x: number
  y: number
  largura: number
  altura: number
  validada: boolean
}

export interface GraficoCalculado {
  /** 'idade' usa `ageDays` (eixo em anos); 'data' usa a data do evento. */
  modoX: 'idade' | 'data'
  dominioX: [number, number]
  dominioY: [number, number]
  pontos: PontoPlotado[]
  linha: string
  faixas: RetanguloFaixa[]
  ticksX: TickEixo[]
  ticksY: TickEixo[]
  area: { x0: number; x1: number; y0: number; y1: number }
  vazio: boolean
}

export const MARGENS_PADRAO: Margens = { topo: 12, direita: 16, base: 28, esquerda: 48 }

/** Escala linear de `dominio` para `faixa` (aceita faixa invertida, como o eixo Y do SVG). */
export function escalaLinear(dominio: [number, number], faixa: [number, number]): (v: number) => number {
  const [d0, d1] = dominio
  const [r0, r1] = faixa
  if (d1 === d0) return () => (r0 + r1) / 2
  return (v) => r0 + ((v - d0) / (d1 - d0)) * (r1 - r0)
}

/** Passo "bonito" (1, 2, 5 × 10ⁿ) para cerca de `alvo` divisões. */
export function passoBonito(intervalo: number, alvo = 4): number {
  if (!(intervalo > 0)) return 1
  const bruto = intervalo / alvo
  const pot = Math.pow(10, Math.floor(Math.log10(bruto)))
  const norm = bruto / pot
  const f = norm <= 1 ? 1 : norm <= 2 ? 2 : norm <= 5 ? 5 : 10
  return f * pot
}

/** Limites e ticks do eixo Y; `incluirZero` ancora o eixo em 0 (peso). */
export function dominioYBonito(min: number, max: number, incluirZero: boolean): { dominio: [number, number]; passo: number } {
  let lo = incluirZero ? Math.min(0, min) : min
  let hi = max
  if (hi - lo <= 0) {
    lo = lo - 1
    hi = hi + 1
  }
  const passo = passoBonito(hi - lo, 4)
  const dlo = incluirZero && lo >= 0 ? 0 : Math.floor(lo / passo) * passo
  const dhi = Math.ceil(hi / passo) * passo
  return { dominio: [dlo, dhi === dlo ? dlo + passo : dhi], passo }
}

const PASSOS_DIAS = [30, 60, 90, 180, 365, 730, 1095, 1825, 3650]

/** Rótulo do eixo X em idade: "3 m", "1 ano", "2 anos". */
export function rotuloIdade(dias: number): string {
  if (dias <= 0) return '0'
  if (dias < 365) return `${Math.round(dias / 30)} m`
  const anos = dias / 365
  const arred = Math.round(anos * 2) / 2
  return `${String(arred).replace('.', ',')} ${arred === 1 ? 'ano' : 'anos'}`
}

function ticksDeDias(d0: number, d1: number): number[] {
  const span = Math.max(d1 - d0, 1)
  const passo = PASSOS_DIAS.find((p) => span / p <= 6) ?? PASSOS_DIAS[PASSOS_DIAS.length - 1]
  const primeiro = Math.ceil(d0 / passo) * passo
  const lista: number[] = []
  for (let v = primeiro; v <= d1 + 1e-9; v += passo) lista.push(v)
  return lista
}

const casasDe = (tipo: TipoSerie): number | undefined => (tipo === 'BCS' ? 0 : undefined)
const fmt = (n: number, casas?: number): string =>
  new Intl.NumberFormat('pt-BR', casas === undefined ? { maximumFractionDigits: Math.abs(n) < 1 ? 3 : 1 } : { minimumFractionDigits: casas, maximumFractionDigits: casas }).format(n)

const SUFIXO_Y: Record<TipoSerie, string> = { WEIGHT: ' kg', TEMPERATURE: ' °C', BCS: '' }

/** Calcula tudo o que o componente desenha. Pontos sem `ageDays` (qualquer um) colocam o eixo em modo data. */
export function calcularGrafico(e: EntradaGrafico): GraficoCalculado {
  const m = e.margens ?? MARGENS_PADRAO
  const x0 = m.esquerda
  const x1 = e.largura - m.direita
  const y0 = e.altura - m.base
  const y1 = m.topo
  const area = { x0, x1, y0, y1 }
  const base: GraficoCalculado = { modoX: 'idade', dominioX: [0, 1], dominioY: [0, 1], pontos: [], linha: '', faixas: [], ticksX: [], ticksY: [], area, vazio: true }
  if (e.pontos.length === 0) return base

  const ordenados = [...e.pontos].sort((a, b) => a.eventAt.localeCompare(b.eventAt))
  const modoX: 'idade' | 'data' = ordenados.every((p) => p.ageDays !== null) ? 'idade' : 'data'
  const primeiraData = ordenados[0].eventAt
  const xDe = (p: PontoSerie): number => (modoX === 'idade' ? (p.ageDays as number) : diasEntre(primeiraData, p.eventAt))
  const todos = ordenados.map((p) => ({ p, x: xDe(p) }))

  const maxX = Math.max(...todos.map((t) => t.x))
  const janela = e.periodo === '6m' ? 183 : e.periodo === '1a' ? 365 : null
  const visiveis = janela === null ? todos : todos.filter((t) => t.x >= maxX - janela)
  const usados = visiveis.length > 0 ? visiveis : todos

  const minXDados = Math.min(...usados.map((t) => t.x))
  const maxXDados = Math.max(...usados.map((t) => t.x))
  // Em "tudo" com idade, o eixo começa em 0 (como no desenho); nos recortes, na janela.
  const dx0 = janela === null && modoX === 'idade' ? 0 : janela === null ? minXDados : Math.max(maxXDados - janela, 0)
  const dx1 = maxXDados === dx0 ? dx0 + 30 : maxXDados + Math.max((maxXDados - dx0) * 0.02, 1)

  // Faixas só podem ser colocadas no eixo de idade; no modo data só entram as que valem para todas as idades.
  const faixasUteis = e.faixas.filter((f) => (f.min !== null || f.max !== null) && (modoX === 'idade' || (f.fromAgeDays === null && f.toAgeDays === null)))

  const valores = usados.map((t) => t.p.value)
  const lim: number[] = [...valores]
  for (const f of faixasUteis) {
    const visivelNaJanela = (f.toAgeDays ?? Infinity) >= dx0 && (f.fromAgeDays ?? -Infinity) <= dx1
    if (!visivelNaJanela && modoX === 'idade') continue
    if (f.min !== null) lim.push(f.min)
    if (f.max !== null) lim.push(f.max)
  }
  const { dominio: dy, passo } = dominioYBonito(Math.min(...lim), Math.max(...lim), e.tipo === 'WEIGHT')

  const sx = escalaLinear([dx0, dx1], [x0, x1])
  const sy = escalaLinear(dy, [y0, y1])

  const ultimoId = usados[usados.length - 1].p.measurementId
  const pontos: PontoPlotado[] = usados.map((t) => ({
    id: t.p.measurementId,
    x: sx(t.x),
    y: sy(t.p.value),
    valor: t.p.value,
    corrigido: t.p.corrected,
    ultimo: t.p.measurementId === ultimoId,
    rotulo: `${formatarData(t.p.eventAt)}: ${fmt(t.p.value, casasDe(e.tipo))}${SUFIXO_Y[e.tipo]}${t.p.corrected ? ', valor corrigido' : ''}`,
  }))
  const linha = pontos.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)} ${p.y.toFixed(1)}`).join(' ')

  const retangulos: RetanguloFaixa[] = []
  for (const f of faixasUteis) {
    const de = Math.max(f.fromAgeDays ?? dx0, dx0)
    const ate = Math.min(f.toAgeDays ?? dx1, dx1)
    if (modoX === 'idade' && ate <= de) continue
    const topoV = Math.min(f.max ?? dy[1], dy[1])
    const baseV = Math.max(f.min ?? dy[0], dy[0])
    if (topoV <= baseV) continue
    const rx0 = modoX === 'idade' ? sx(de) : x0
    const rx1 = modoX === 'idade' ? sx(ate) : x1
    retangulos.push({ x: rx0, y: sy(topoV), largura: rx1 - rx0, altura: sy(baseV) - sy(topoV), validada: f.validated })
  }

  const ticksY: TickEixo[] = []
  for (let v = dy[0]; v <= dy[1] + passo / 1000; v += passo) {
    const r = Math.round(v * 1000) / 1000
    ticksY.push({ pos: sy(r), rotulo: `${fmt(r, casasDe(e.tipo))}${SUFIXO_Y[e.tipo]}` })
  }
  const ticksX: TickEixo[] = ticksDeDias(dx0, dx1).map((d) => ({
    pos: sx(d),
    rotulo: modoX === 'idade' ? rotuloIdade(d) : formatarDataCurtaDeOffset(primeiraData, d),
  }))

  return { modoX, dominioX: [dx0, dx1], dominioY: dy, pontos, linha, faixas: retangulos, ticksX, ticksY, area, vazio: false }
}

function formatarDataCurtaDeOffset(inicio: string, dias: number): string {
  // `formatarData` aplica o fuso de São Paulo ("dd/mm/aaaa"), igual ao resto da tela.
  const [d, m, a] = formatarData(inicio).split('/').map(Number)
  const dt = new Date(Date.UTC(a, m - 1, d + dias))
  return `${String(dt.getUTCDate()).padStart(2, '0')}/${String(dt.getUTCMonth() + 1).padStart(2, '0')}`
}
