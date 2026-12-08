/**
 * Cliente da API (docs/contratos-api.md §1). Não importa stores nem views:
 * a store de sessão se registra por `configurarSessao`.
 *
 * - Bearer token e `X-Correlation-Id` (UUID) em toda requisição.
 * - 401 em rota autenticada: renova o token uma única vez (single-flight, várias requisições esperam a mesma
 *   renovação), repete a requisição original uma vez; se falhar de novo, chama `aoExpirar`.
 * - Erros viram `ProblemaApi` (RFC 7807), inclusive corpo não JSON e falha de rede (status 0).
 * - Listagens por cursor (ADR-008): `listar` e `PaginadorCursor`.
 */
import type { FieldError, Page, ParametrosLista, Problem } from '@/types/api'
import { uuidV4 } from '@/utils/uuid'

export const BASE_API: string = import.meta.env.VITE_API_URL ?? '/api'
/** Prefixos versionados (contratos §1.1). Cada rota informada ao cliente começa pelo prefixo. */
export const PREFIXO_WEB = '/web/v1'
export const PREFIXO_ADMIN = '/admin/v1'

export const CABECALHO_CORRELACAO = 'X-Correlation-Id'
/** Código usado quando a sessão terminou enquanto a requisição estava em andamento. */
export const SESSAO_ENCERRADA = 'sessao-encerrada'

const MENSAGEM_REDE = 'Não foi possível falar com o servidor. Verifique a conexão e tente de novo.'
const MENSAGEM_GENERICA = 'Falha na comunicação com o servidor. Tente de novo em instantes.'

/** Erro da API no formato RFC 7807, com erros por campo. `status` 0 = sem resposta (rede) ou sessão encerrada. */
export class ProblemaApi extends Error {
  readonly status: number
  /** `type` do problema, ex.: "urn:petlives:problem:invalid-credentials". */
  readonly tipo: string
  readonly titulo: string
  readonly detalhe: string | null
  readonly instancia: string
  readonly correlationId: string | null
  readonly erros: FieldError[]
  /** Campos extras do corpo (ex.: `lockedUntil` no 423 do login). */
  readonly extensoes: Record<string, unknown>

  constructor(init: {
    status: number
    tipo?: string
    titulo?: string
    detalhe?: string | null
    instancia?: string
    correlationId?: string | null
    erros?: FieldError[]
    extensoes?: Record<string, unknown>
  }) {
    const titulo = init.titulo ?? MENSAGEM_GENERICA
    super(init.detalhe || titulo)
    this.name = 'ProblemaApi'
    this.status = init.status
    this.tipo = init.tipo ?? 'about:blank'
    this.titulo = titulo
    this.detalhe = init.detalhe ?? null
    this.instancia = init.instancia ?? ''
    this.correlationId = init.correlationId ?? null
    this.erros = init.erros ?? []
    this.extensoes = init.extensoes ?? {}
  }

  /** Último trecho do `type` ("invalid-credentials", "field-conflict", "not-found"...). */
  get slug(): string {
    const i = this.tipo.lastIndexOf(':')
    return i >= 0 ? this.tipo.slice(i + 1) : this.tipo
  }
  get semResposta(): boolean {
    return this.status === 0
  }
  /** Erros de um campo (caminho camelCase, ex.: "items[0].quantity"). */
  errosDoCampo(campo: string): FieldError[] {
    return this.erros.filter((e) => e.field === campo)
  }
  /** Primeira mensagem de erro do campo, se houver. */
  mensagemDoCampo(campo: string): string | null {
    return this.errosDoCampo(campo)[0]?.message ?? null
  }
  /** Sugestão de correção do limite rígido (398 vira 39.8), se a API mandou. */
  get sugestao(): { campo: string; valor: number } | null {
    const e = this.erros.find((x) => typeof x.suggestion === 'number')
    return e ? { campo: e.field, valor: e.suggestion as number } : null
  }
}

/** Texto pt-BR para mostrar ao usuário a partir de um erro da API ou de rede. */
export function mensagemDeErro(e: unknown): string {
  if (e instanceof ProblemaApi) {
    if (e.status === 0) return e.semResposta && e.slug === SESSAO_ENCERRADA ? 'Sua sessão terminou.' : MENSAGEM_REDE
    if (e.status === 429) return 'Muitas tentativas. Aguarde um instante e tente de novo.'
    return e.detalhe || e.titulo
  }
  return MENSAGEM_REDE
}

/** Converte a resposta de erro em ProblemaApi: aceita application/problem+json, JSON qualquer e texto/HTML. */
export async function lerProblema(resp: Response): Promise<ProblemaApi> {
  const idHeader = resp.headers.get(CABECALHO_CORRELACAO)
  let corpo: unknown = null
  try {
    corpo = JSON.parse(await resp.text())
  } catch {
    corpo = null
  }
  if (corpo && typeof corpo === 'object' && !Array.isArray(corpo)) {
    const o = corpo as Record<string, unknown>
    const { type, title, status, detail, instance, correlationId, errors, ...resto } = o
    return new ProblemaApi({
      status: typeof status === 'number' ? status : resp.status,
      tipo: typeof type === 'string' ? type : undefined,
      titulo: typeof title === 'string' ? title : undefined,
      detalhe: typeof detail === 'string' ? detail : null,
      instancia: typeof instance === 'string' ? instance : '',
      correlationId: typeof correlationId === 'string' ? correlationId : idHeader,
      erros: Array.isArray(errors) ? (errors.filter((e) => e && typeof e === 'object') as FieldError[]) : [],
      extensoes: resto,
    })
  }
  return new ProblemaApi({ status: resp.status, correlationId: idHeader })
}

// ---------------------------------------------------------------- integração com a sessão

export interface ConfigSessao {
  /** Token de acesso atual (ou null). */
  obterAcesso: () => string | null
  /**
   * Renova os tokens e os instala. Devolve true se renovou, false se o servidor recusou o refresh
   * (sessão acabou). Deve lançar ProblemaApi de rede (status 0) sem encerrar a sessão.
   */
  renovar: () => Promise<boolean>
  /** A sessão acabou (refresh recusado ou 401 repetido): a store limpa e a interface pede novo login. */
  aoExpirar: () => void
}

let sessao: ConfigSessao = { obterAcesso: () => null, renovar: async () => false, aoExpirar: () => {} }
/** A store de sessão registra aqui como obter token, renovar e expirar (services não importam stores). */
export function configurarSessao(c: ConfigSessao): void {
  sessao = c
}

let renovacaoEmCurso: Promise<boolean> | null = null
/** Renovação single-flight: chamadas simultâneas esperam a mesma promessa. */
function renovarUmaVez(): Promise<boolean> {
  renovacaoEmCurso ??= sessao.renovar().finally(() => {
    renovacaoEmCurso = null
  })
  return renovacaoEmCurso
}

const limpadores: Array<() => void> = []
/** Muda a cada saída: resposta de requisição feita na sessão anterior é descartada (não vaza para o próximo login). */
let geracaoSessao = 0
/** Stores registram aqui como apagar seus dados ao sair da sessão (evita import circular com a SessaoStore). */
export function aoSair(fn: () => void): void {
  limpadores.push(fn)
}
export function executarLimpadores(): void {
  geracaoSessao++
  renovacaoEmCurso = null
  for (const fn of limpadores) fn()
}

// ---------------------------------------------------------------- requisição

export type Metodo = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
export type ConsultaUrl = Record<string, string | number | boolean | null | undefined>

export interface OpcoesRequisicao {
  metodo?: Metodo
  /** Corpo JSON (objeto/array) ou FormData. */
  corpo?: unknown
  consulta?: ConsultaUrl
  /** false em login/refresh/forgot/reset: sem Bearer e sem renovação em 401. Padrão true. */
  autenticada?: boolean
  sinal?: AbortSignal
  cabecalhos?: Record<string, string>
  /** Como ler a resposta de sucesso. Padrão 'json'. */
  resposta?: 'json' | 'texto' | 'blob'
}

export function montarUrl(caminho: string, consulta?: ConsultaUrl): string {
  const qs = new URLSearchParams()
  for (const [k, v] of Object.entries(consulta ?? {})) {
    if (v === undefined || v === null || v === '') continue
    qs.set(k, String(v))
  }
  const s = qs.toString()
  return `${BASE_API}${caminho}${s ? `?${s}` : ''}`
}

async function enviar(url: string, op: OpcoesRequisicao, token: string | null): Promise<Response> {
  const ehForm = typeof FormData !== 'undefined' && op.corpo instanceof FormData
  const temCorpo = op.corpo !== undefined && op.corpo !== null
  const headers: Record<string, string> = {
    Accept: 'application/json, application/problem+json',
    [CABECALHO_CORRELACAO]: uuidV4(),
    ...(temCorpo && !ehForm ? { 'Content-Type': 'application/json' } : {}),
    ...(token ? { Authorization: `Bearer ${token}` } : {}),
    ...(op.cabecalhos ?? {}),
  }
  try {
    const init: RequestInit = {
      method: op.metodo ?? 'GET',
      headers,
      body: temCorpo ? (ehForm ? (op.corpo as FormData) : JSON.stringify(op.corpo)) : undefined,
      signal: op.sinal,
    }
    // Build de demonstração: o "servidor" roda no navegador (src/demo). Em build normal este ramo some (`__DEMO__` é false).
    if (__DEMO__) {
      const { demoFetch } = await import('@/demo/servidor')
      return await demoFetch(url, init)
    }
    return await fetch(url, init)
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') throw e
    throw new ProblemaApi({ status: 0, titulo: MENSAGEM_REDE, detalhe: MENSAGEM_REDE })
  }
}

/** Requisição à API. `caminho` inclui o prefixo versionado ("/web/v1/animals"). */
export async function requisitar<T>(caminho: string, op: OpcoesRequisicao = {}): Promise<T> {
  const geracao = geracaoSessao
  const autenticada = op.autenticada !== false
  const url = montarUrl(caminho, op.consulta)
  let tokenUsado = autenticada ? sessao.obterAcesso() : null
  let resp = await enviar(url, op, tokenUsado)

  if (resp.status === 401 && autenticada) {
    // Outra requisição pode já ter renovado enquanto esta voava: então só repete com o token novo.
    const atual = sessao.obterAcesso()
    const jaRenovado = atual !== null && atual !== tokenUsado
    const renovou = jaRenovado ? true : await renovarUmaVez()
    if (geracao !== geracaoSessao) throw new ProblemaApi({ status: 0, tipo: SESSAO_ENCERRADA, titulo: 'Sessão encerrada.' })
    if (!renovou) {
      sessao.aoExpirar()
      throw await lerProblema(resp)
    }
    tokenUsado = sessao.obterAcesso()
    resp = await enviar(url, op, tokenUsado)
    if (resp.status === 401) {
      sessao.aoExpirar()
      throw await lerProblema(resp)
    }
  }

  if (geracao !== geracaoSessao) throw new ProblemaApi({ status: 0, tipo: SESSAO_ENCERRADA, titulo: 'Sessão encerrada.' })
  if (!resp.ok) throw await lerProblema(resp)
  if (resp.status === 204) return undefined as T
  try {
    if (op.resposta === 'blob') return (await resp.blob()) as T
    if (op.resposta === 'texto') return (await resp.text()) as T
    return (await resp.json()) as T
  } catch {
    throw new ProblemaApi({ status: resp.status, titulo: MENSAGEM_GENERICA, correlationId: resp.headers.get(CABECALHO_CORRELACAO) })
  }
}

/** Cliente com prefixo fixo. Use `apiWeb` (portal) e `apiAdmin` (cadastros administrativos). */
export class ClienteApi {
  constructor(readonly prefixo: string) {}

  obter<T>(caminho: string, consulta?: ConsultaUrl, op: OpcoesRequisicao = {}): Promise<T> {
    return requisitar<T>(this.prefixo + caminho, { ...op, consulta })
  }
  criar<T>(caminho: string, corpo?: unknown, op: OpcoesRequisicao = {}): Promise<T> {
    return requisitar<T>(this.prefixo + caminho, { ...op, metodo: 'POST', corpo })
  }
  atualizar<T>(caminho: string, corpo: unknown, op: OpcoesRequisicao = {}): Promise<T> {
    return requisitar<T>(this.prefixo + caminho, { ...op, metodo: 'PATCH', corpo })
  }
  substituir<T>(caminho: string, corpo: unknown, op: OpcoesRequisicao = {}): Promise<T> {
    return requisitar<T>(this.prefixo + caminho, { ...op, metodo: 'PUT', corpo })
  }
  excluir(caminho: string, op: OpcoesRequisicao = {}): Promise<void> {
    return requisitar<void>(this.prefixo + caminho, { ...op, metodo: 'DELETE' })
  }
  /** GET de listagem com cursor (ADR-008). */
  listar<T>(caminho: string, parametros: ParametrosLista = {}, op: OpcoesRequisicao = {}): Promise<Page<T>> {
    return this.obter<Page<T>>(caminho, parametros as ConsultaUrl, op)
  }
}

export const apiWeb = new ClienteApi(PREFIXO_WEB)
export const apiAdmin = new ClienteApi(PREFIXO_ADMIN)

// ---------------------------------------------------------------- paginação por cursor

/** Tamanho de página padrão do contrato (§1.2). */
export const LIMITE_PADRAO = 20

/**
 * Acumula páginas de uma listagem por cursor para o padrão "Carregar mais" (ADR-008).
 * Envolva em `reactive(...)` (ou guarde em `estado` de uma store) para a interface reagir.
 * `restantes` = `totalCount` menos o que já foi carregado (alimenta "Carregar anteriores (43)").
 */
export class PaginadorCursor<T> {
  itens: T[] = []
  nextCursor: string | null = null
  totalCount = 0
  carregando = false
  carregado = false
  erro: ProblemaApi | null = null
  private versao = 0

  constructor(private readonly buscar: (cursor: string | null) => Promise<Page<T>>) {}

  get temMais(): boolean {
    return this.nextCursor !== null
  }
  get restantes(): number {
    return Math.max(this.totalCount - this.itens.length, 0)
  }
  get vazio(): boolean {
    return this.carregado && this.itens.length === 0
  }

  /** Recarrega do início (filtro novo ou "Tentar de novo"). Descarta respostas de buscas anteriores. */
  async carregarPrimeira(): Promise<void> {
    const v = ++this.versao
    this.carregando = true
    this.erro = null
    try {
      const p = await this.buscar(null)
      if (v !== this.versao) return
      this.itens = p.items
      this.nextCursor = p.nextCursor
      this.totalCount = p.totalCount
      this.carregado = true
    } catch (e) {
      if (v !== this.versao) return
      this.erro = e instanceof ProblemaApi ? e : new ProblemaApi({ status: 0, titulo: MENSAGEM_REDE })
    } finally {
      if (v === this.versao) this.carregando = false
    }
  }

  /** Busca a próxima página e acrescenta. Sem efeito se não há mais ou já está carregando. */
  async carregarMais(): Promise<void> {
    if (!this.temMais || this.carregando) return
    const v = this.versao
    this.carregando = true
    this.erro = null
    try {
      const p = await this.buscar(this.nextCursor)
      if (v !== this.versao) return
      this.itens = [...this.itens, ...p.items]
      this.nextCursor = p.nextCursor
      this.totalCount = p.totalCount
    } catch (e) {
      if (v !== this.versao) return
      this.erro = e instanceof ProblemaApi ? e : new ProblemaApi({ status: 0, titulo: MENSAGEM_REDE })
    } finally {
      if (v === this.versao) this.carregando = false
    }
  }

  reiniciar(): void {
    this.versao++
    this.itens = []
    this.nextCursor = null
    this.totalCount = 0
    this.carregando = false
    this.carregado = false
    this.erro = null
  }
}

/** Atalho: cria um paginador para `GET caminho` com filtros fixos. */
/** Paginador por cursor. Página malformada (sem `items`) vira lista vazia em vez de quebrar a tela. */
export function paginadorDe<T>(cliente: ClienteApi, caminho: string, filtros: () => ParametrosLista = () => ({})): PaginadorCursor<T> {
  return new PaginadorCursor<T>(async (cursor) => {
    const p = await cliente.listar<T>(caminho, { limit: LIMITE_PADRAO, ...filtros(), cursor })
    const itens = Array.isArray(p?.items) ? p.items : []
    return { items: itens, nextCursor: p?.nextCursor ?? null, totalCount: typeof p?.totalCount === 'number' ? p.totalCount : itens.length }
  })
}

export type { Problem }
