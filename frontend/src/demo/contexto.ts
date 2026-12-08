/** Contexto de uma requisição ao servidor simulado, tabela de rotas e utilidades de escopo/perfil usadas pelos handlers. */
import type { Perfil, SourceDevice } from '@/types/api'
import type { UserMe } from '@/types/usuario'
import type { AnimalRec, Banco, UsuarioRec } from './banco'
import { animalVisivel } from './derivados'
import { auditar } from './auditoriaDemo'
import { autorRef, enderecoRef } from './refs'
import { ProblemaDemo, idNovo, naoEncontrado, proibido, type Consulta } from './util'

export type Area = 'web' | 'admin'

export interface Ctx {
  b: Banco
  /** Usuário autenticado (rotas públicas recebem um usuário "vazio" e não devem usá-lo). */
  u: UsuarioRec
  q: Consulta
  /** Parâmetros do caminho, já decodificados, na ordem em que aparecem. */
  p: string[]
  /** Corpo JSON da requisição (ou `{}`). */
  corpo: any
  agora: Date
  area: Area
}

/** Resposta explícita (status diferente de 200, sem corpo ou com corpo não JSON). */
export class Res {
  constructor(
    readonly status: number,
    readonly corpo?: unknown,
    readonly tipo?: string,
    readonly cabecalhos: Record<string, string> = {},
  ) {}
}
export const criado = (corpo: unknown): Res => new Res(201, corpo)
export const semConteudo = (): Res => new Res(204)
export const aceito = (): Res => new Res(202)

export type Handler = (c: Ctx) => unknown

export interface Rota {
  area: Area
  metodo: string
  re: RegExp
  h: Handler
  publica: boolean
}

/** `/animals/:id/timeline` vira uma expressão regular com um grupo por parâmetro. */
export function rota(area: Area, metodo: string, caminho: string, h: Handler, publica = false): Rota {
  const re = new RegExp(`^${caminho.replace(/:[a-zA-Z]+/g, '([^/]+)')}$`)
  return { area, metodo, re, h, publica }
}

// ---------------------------------------------------------------- perfis e escopo

export function exigir(u: UsuarioRec, ...perfis: Perfil[]): void {
  if (!perfis.includes(u.profile)) throw proibido()
}

export const origemDe = (u: UsuarioRec): SourceDevice => (u.profile === 'TUTOR' ? 'TUTOR_PORTAL' : 'WEB_PORTAL')

/** Endereços que o usuário enxerga (ADMIN: todos; TUTOR: vínculo + endereços dos seus animais). */
export function enderecosVisiveis(b: Banco, u: UsuarioRec): string[] {
  if (u.profile === 'ADMIN') return b.addresses.map((a) => a.id)
  if (u.profile === 'TUTOR') return [...new Set([...u.addressIds, ...b.animals.filter((a) => a.tutorId === u.tutorId).map((a) => a.addressId)])]
  return u.addressIds
}

export const emEscopo = (b: Banco, u: UsuarioRec, addressId: string): boolean => enderecosVisiveis(b, u).includes(addressId)

/** Empresas do escopo: ADMIN todas; demais, as dos vínculos (e as dos endereços visíveis). */
export function empresasVisiveis(b: Banco, u: UsuarioRec): string[] {
  if (u.profile === 'ADMIN') return b.companies.map((c) => c.id)
  const dosEnderecos = b.addresses.filter((a) => enderecosVisiveis(b, u).includes(a.id)).map((a) => a.companyId)
  return [...new Set([...u.companyIds, ...dosEnderecos])]
}

/** Animal visível (senão 404, sem revelar que existe). */
export function animalDoEscopo(b: Banco, u: UsuarioRec, id: string): AnimalRec {
  const a = b.animals.find((x) => x.id === id)
  if (!a || !animalVisivel(b, u, a)) throw naoEncontrado()
  return a
}

/** Animal em que o usuário pode registrar dados clínicos (VET com vínculo ao endereço do animal). */
export function animalParaEscrita(b: Banco, u: UsuarioRec, id: string, ...perfis: Perfil[]): AnimalRec {
  const a = animalDoEscopo(b, u, id)
  exigir(u, ...(perfis.length ? perfis : (['VET'] as Perfil[])))
  if (u.profile === 'VET' && !u.addressIds.includes(a.addressId)) throw proibido('O animal está fora do seu escopo de escrita.')
  return a
}

export const enderecoEmEscopoOuErro = (b: Banco, u: UsuarioRec, addressId: string): void => {
  if (!b.addresses.some((a) => a.id === addressId) || !emEscopo(b, u, addressId)) throw proibido('Endereço fora do seu escopo.')
}

// ---------------------------------------------------------------- utilidades de entrada

export const idDe = (corpo: any): string => (typeof corpo?.id === 'string' && corpo.id ? corpo.id : idNovo())

/** Valida o motivo de uma correção (5 a 500 caracteres). */
export function exigirMotivo(corpo: any): string {
  const m = typeof corpo?.correctionReason === 'string' ? corpo.correctionReason.trim() : ''
  if (m.length < 5 || m.length > 500) {
    throw new ProblemaDemo(400, 'validation-error', 'Dados inválidos', 'Informe o motivo da correção (5 a 500 caracteres).', [
      { field: 'correctionReason', code: m ? 'INVALID_LENGTH' : 'REQUIRED', message: 'Informe o motivo da correção (5 a 500 caracteres).' },
    ])
  }
  return m
}

/** Registra na trilha de auditoria (aparece na tela "Auditoria"). */
export function aud(c: Ctx, acao: string, entidade: string, id: string | null, addressId: string | null = null, mudancas: Record<string, unknown> | null = null): void {
  auditar(c.b, c.u, acao, entidade, id, addressId, mudancas, c.agora)
}

/** Lista com busca textual simples (sem acento, sem maiúsculas) sobre os campos informados. */
export const contem = (texto: unknown, termo: string): boolean => String(texto ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().includes(termo)
export const termoDe = (q: Consulta): string => (q.texto('q') ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim()

// ---------------------------------------------------------------- UserMe

export function usuarioMe(b: Banco, u: UsuarioRec): UserMe {
  const global = u.profile === 'ADMIN'
  const empresas = global ? [] : empresasVisiveis(b, u).map((id) => b.companies.find((c) => c.id === id)).filter((c): c is NonNullable<typeof c> => !!c)
  const enderecos = global ? [] : enderecosVisiveis(b, u).map((id) => enderecoRef(b, id))
  const primeiro = u.name.split(' ')[0] ?? ''
  const feminino = /a$/i.test(primeiro)
  const rotulo: Record<Perfil, string> = {
    ADMIN: 'Administrador',
    VET: feminino ? 'Veterinária' : 'Veterinário',
    OBSERVER: 'Observador',
    TUTOR: feminino ? 'Tutora' : 'Tutor',
  }
  const abertos = u.profile === 'ADMIN' || u.profile === 'VET' ? b.conflicts.filter((x) => x.state === 'OPEN').length : 0
  return {
    id: u.id,
    name: u.name,
    email: u.email,
    profile: u.profile,
    tutorId: u.tutorId,
    companies: empresas.map((c) => ({ id: c.id, name: c.tradeName ?? c.legalName })),
    addresses: enderecos,
    effectiveScope: { global, companyIds: global ? [] : empresas.map((c) => c.id), addressIds: global ? [] : enderecos.map((e) => e.id) },
    counters: { openSyncConflicts: abertos },
    displaySubtitle: `${rotulo[u.profile]} · ${empresas[0] ? (empresas[0].tradeName ?? empresas[0].legalName) : 'Unisul'}`,
  }
}

export { autorRef }
