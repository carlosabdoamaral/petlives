/** Utilitários do servidor simulado: ids determinísticos, datas relativas, paginação por cursor e erros RFC 7807. */
import type { FieldError, Page } from '@/types/api'

// ---------------------------------------------------------------- ids

/** UUID determinístico a partir de uma chave (links diretos sobrevivem a "Restaurar dados"). */
export function idDet(chave: string): string {
  let h1 = 0xdeadbeef ^ 0x9e3779b9
  let h2 = 0x41c6ce57 ^ 0x85ebca6b
  let h3 = 0x1b873593
  let h4 = 0xcc9e2d51
  for (let i = 0; i < chave.length; i++) {
    const c = chave.charCodeAt(i)
    h1 = Math.imul(h1 ^ c, 2654435761)
    h2 = Math.imul(h2 ^ c, 1597334677)
    h3 = Math.imul(h3 ^ c, 2246822519)
    h4 = Math.imul(h4 ^ c, 3266489917)
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507) ^ Math.imul(h2 ^ (h2 >>> 13), 3266489909)
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507) ^ Math.imul(h3 ^ (h3 >>> 13), 3266489909)
  h3 = Math.imul(h3 ^ (h3 >>> 16), 2246822507) ^ Math.imul(h4 ^ (h4 >>> 13), 3266489909)
  h4 = Math.imul(h4 ^ (h4 >>> 16), 2246822507) ^ Math.imul(h1 ^ (h1 >>> 13), 3266489909)
  const hex = [h1, h2, h3, h4].map((n) => (n >>> 0).toString(16).padStart(8, '0')).join('')
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-4${hex.slice(13, 16)}-a${hex.slice(17, 20)}-${hex.slice(20, 32)}`
}

let contador = 0
/** Id novo para registros criados durante a demonstração. */
export function idNovo(): string {
  contador++
  return idDet(`novo:${Date.now()}:${contador}:${Math.random()}`)
}

/** PRNG determinístico (mulberry32). */
export function prng(semente: number): () => number {
  let a = semente >>> 0
  return () => {
    a = (a + 0x6d2b79f5) >>> 0
    let t = a
    t = Math.imul(t ^ (t >>> 15), t | 1)
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

// ---------------------------------------------------------------- datas

const DIA_MS = 86_400_000

export const iso = (d: Date | number): string => new Date(d).toISOString().replace(/\.\d{3}Z$/, 'Z')
/** AAAA-MM-DD no fuso do navegador (a demonstração roda no horário de quem apresenta). */
export function dataLocal(d: Date | number = Date.now()): string {
  const x = new Date(d)
  return `${x.getFullYear()}-${String(x.getMonth() + 1).padStart(2, '0')}-${String(x.getDate()).padStart(2, '0')}`
}
export const somarDias = (d: Date | number, n: number): Date => new Date(new Date(d).getTime() + n * DIA_MS)
export const diasEntre = (a: Date | number, b: Date | number): number => Math.floor((new Date(b).getTime() - new Date(a).getTime()) / DIA_MS)
/** Data pura (AAAA-MM-DD) → Date ao meio-dia local. */
export const dataPura = (s: string): Date => new Date(`${s.slice(0, 10)}T12:00:00`)
export const idadeEmDias = (nasc: string | null, ref: Date | number = Date.now()): number | null => (nasc ? diasEntre(dataPura(nasc), ref) : null)
export function idadeEmMeses(nasc: string | null, ref: Date | number = Date.now()): number | null {
  if (!nasc) return null
  const n = dataPura(nasc)
  const r = new Date(ref)
  return Math.max(0, (r.getFullYear() - n.getFullYear()) * 12 + (r.getMonth() - n.getMonth()) - (r.getDate() < n.getDate() ? 1 : 0))
}
/** Início do dia local de `d`. */
export const inicioDoDia = (d: Date | number = Date.now()): Date => {
  const x = new Date(d)
  x.setHours(0, 0, 0, 0)
  return x
}

export const arredondar = (v: number, casas: number): number => {
  const f = 10 ** casas
  return Math.round(v * f) / f
}
export const virgula = (v: number, casas = 1): string => arredondar(v, casas).toLocaleString('pt-BR', { minimumFractionDigits: 0, maximumFractionDigits: casas })

export const semAcento = (s: string): string => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase()

// ---------------------------------------------------------------- erros

export class ProblemaDemo extends Error {
  constructor(
    readonly status: number,
    readonly slug: string,
    readonly titulo: string,
    readonly detalhe: string | null = null,
    readonly erros: FieldError[] = [],
    readonly extras: Record<string, unknown> = {},
  ) {
    super(detalhe ?? titulo)
  }
}

export const naoEncontrado = (): ProblemaDemo => new ProblemaDemo(404, 'not-found', 'Não encontrado', 'Registro não encontrado ou fora do seu escopo.')
export const proibido = (detalhe = 'Você não tem permissão para esta ação.'): ProblemaDemo => new ProblemaDemo(403, 'forbidden', 'Acesso negado', detalhe)
export const invalido = (erros: FieldError[], detalhe = 'Revise os campos informados.'): ProblemaDemo =>
  new ProblemaDemo(400, 'validation-error', 'Dados inválidos', detalhe, erros)
export const campoObrigatorio = (field: string): FieldError => ({ field, code: 'REQUIRED', message: 'Campo obrigatório.' })

// ---------------------------------------------------------------- paginação

export interface Consulta {
  texto(nome: string): string | undefined
  numero(nome: string): number | undefined
  logico(nome: string): boolean | undefined
  lista(nome: string): string[]
}

export function consultaDe(params: URLSearchParams): Consulta {
  const texto = (n: string): string | undefined => {
    const v = params.get(n)
    return v === null || v === '' ? undefined : v
  }
  return {
    texto,
    numero: (n) => {
      const v = Number(texto(n))
      return Number.isFinite(v) && texto(n) !== undefined ? v : undefined
    },
    logico: (n) => (texto(n) === undefined ? undefined : texto(n) === 'true'),
    lista: (n) =>
      (texto(n) ?? '')
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean),
  }
}

/** Pagina por cursor opaco (aqui, o deslocamento). */
export function paginar<T>(itens: T[], q: Consulta, limitePadrao = 20): Page<T> {
  const limite = Math.min(Math.max(Math.floor(q.numero('limit') ?? limitePadrao), 1), 100)
  const inicio = Math.max(Math.floor(Number(q.texto('cursor') ?? 0)) || 0, 0)
  const fim = inicio + limite
  return { items: itens.slice(inicio, fim), nextCursor: fim < itens.length ? String(fim) : null, totalCount: itens.length }
}

export const paginaVazia = <T>(): Page<T> => ({ items: [] as T[], nextCursor: null, totalCount: 0 })

export const clonar = <T>(v: T): T => JSON.parse(JSON.stringify(v)) as T
