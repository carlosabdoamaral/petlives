/**
 * Servidor simulado da demonstração: no lugar de `fetch`, `api.ts` chama `demoFetch` (só no build `--mode demo`).
 * Responde com objetos `Response` de verdade (JSON, `application/problem+json`, CSV), então a renovação de token em
 * 401, a leitura de erros RFC 7807 e a paginação por cursor do portal funcionam sem nenhuma adaptação.
 * Os dados ficam em memória e são gravados no localStorage (`petlives.demo.v1`); ver `banco.ts`.
 */
import type { TokenResponse } from '@/types/usuario'
import { gravarAgora, obterBanco, salvar, type Banco, type UsuarioRec } from './banco'
import { type Ctx, Res, rota, semConteudo, type Rota, usuarioMe } from './contexto'
import { auditar } from './auditoriaDemo'
import { rotasAdmin } from './rotasAdmin'
import { rotasPainel } from './rotasPainel'
import { rotasRegistros } from './rotasRegistros'
import { rotasWeb } from './rotasWeb'
import { SENHA_DEMO } from './usuariosDemo'
import { ProblemaDemo, consultaDe, iso, paginaVazia } from './util'

const ACESSO_MS = 24 * 3_600_000
const RENOVACAO_MS = 8 * 24 * 3_600_000
const MENSAGEM_INDISPONIVEL = 'Indisponível na demonstração: este ambiente não envia e-mails nem redefine senhas. Entre com qualquer usuário listado e a senha "demo".'

// ---------------------------------------------------------------- tokens (sem assinatura: é uma demonstração)

type Prefixo = 'demo' | 'demor'
const emitir = (prefixo: Prefixo, userId: string, ms: number): string => `${prefixo}.${userId}.${Date.now() + ms}`

function lerToken(token: string | null | undefined, prefixo: Prefixo): { userId: string; expira: number } | null {
  if (!token) return null
  const [p, userId, exp] = token.split('.')
  const expira = Number(exp)
  if (p !== prefixo || !userId || !Number.isFinite(expira)) return null
  return { userId, expira }
}

function tokensDe(b: Banco, u: UsuarioRec): TokenResponse {
  const agora = Date.now()
  return {
    accessToken: emitir('demo', u.id, ACESSO_MS),
    accessTokenExpiresAt: iso(agora + ACESSO_MS),
    refreshToken: emitir('demor', u.id, RENOVACAO_MS),
    refreshTokenExpiresAt: iso(agora + RENOVACAO_MS),
    user: usuarioMe(b, u),
  }
}

// ---------------------------------------------------------------- autenticação (A1 a A6)

const indisponivel = (): never => {
  throw new ProblemaDemo(503, 'unavailable-in-demo', 'Indisponível na demonstração', MENSAGEM_INDISPONIVEL)
}

const rotasAuth: Rota[] = [
  rota(
    'web',
    'POST',
    '/auth/login',
    (c) => {
      const email = String(c.corpo.email ?? '').trim().toLowerCase()
      const u = c.b.users.find((x) => x.email.toLowerCase() === email)
      if (!u || u.status !== 'ACTIVE' || c.corpo.password !== SENHA_DEMO) {
        throw new ProblemaDemo(401, 'invalid-credentials', 'Credenciais inválidas', 'E-mail ou senha incorretos.')
      }
      u.lastLoginAt = iso(c.agora)
      auditar(c.b, u, 'LOGIN', 'app_user', u.id, null, null, c.agora)
      return tokensDe(c.b, u)
    },
    true,
  ),
  rota(
    'web',
    'POST',
    '/auth/refresh',
    (c) => {
      const t = lerToken(c.corpo.refreshToken, 'demor')
      const u = t && t.expira > Date.now() ? c.b.users.find((x) => x.id === t.userId) : undefined
      if (!u || u.status !== 'ACTIVE') throw new ProblemaDemo(401, 'invalid-refresh-token', 'Sessão expirada', 'Sua sessão terminou. Entre novamente.')
      return tokensDe(c.b, u)
    },
    true,
  ),
  rota('web', 'POST', '/auth/logout', () => semConteudo()),
  rota('web', 'POST', '/auth/forgot-password', indisponivel, true),
  rota('web', 'POST', '/auth/reset-password', indisponivel, true),
]

const TODAS: Rota[] = [...rotasAuth, ...rotasWeb, ...rotasRegistros, ...rotasPainel, ...rotasAdmin]

// ---------------------------------------------------------------- respostas

const JSON_TIPO = 'application/json'

function cabecalhos(correlacao: string | null, tipo?: string, extras: Record<string, string> = {}): Headers {
  const h = new Headers(extras)
  if (tipo) h.set('Content-Type', tipo)
  if (correlacao) h.set('X-Correlation-Id', correlacao)
  return h
}

function responder(r: unknown, correlacao: string | null): Response {
  if (r instanceof Res) {
    const sem = r.status === 204 || r.status === 202 || r.corpo === undefined
    if (sem) return new Response(null, { status: r.status, headers: cabecalhos(correlacao) })
    if (r.tipo) return new Response(r.corpo as string, { status: r.status, headers: cabecalhos(correlacao, r.tipo, r.cabecalhos) })
    return new Response(JSON.stringify(r.corpo), { status: r.status, headers: cabecalhos(correlacao, JSON_TIPO, r.cabecalhos) })
  }
  if (r === undefined) return new Response(null, { status: 204, headers: cabecalhos(correlacao) })
  return new Response(JSON.stringify(r), { status: 200, headers: cabecalhos(correlacao, JSON_TIPO) })
}

function problema(p: ProblemaDemo, instancia: string, correlacao: string | null): Response {
  const corpo = {
    type: `urn:petlives:problem:${p.slug}`,
    title: p.titulo,
    status: p.status,
    detail: p.detalhe,
    instance: instancia,
    correlationId: correlacao ?? '',
    ...(p.erros.length ? { errors: p.erros } : {}),
    ...p.extras,
  }
  return new Response(JSON.stringify(corpo), { status: p.status, headers: cabecalhos(correlacao, 'application/problem+json') })
}

const dormir = (ms: number): Promise<void> => new Promise((r) => setTimeout(r, ms))
/** Um respiro curto para a interface mostrar carregamento como num servidor de verdade (zero nos testes). */
const latencia = (): Promise<void> => (import.meta.env.MODE === 'test' ? Promise.resolve() : dormir(35 + Math.random() * 85))

const ANONIMO = { id: '', name: '', email: '', profile: 'TUTOR', status: 'ACTIVE', tutorId: null, companyIds: [], addressIds: [], lastLoginAt: null, version: 0 } as UsuarioRec

// ---------------------------------------------------------------- entrada

/** Equivalente a `fetch(url, init)`, respondido pelo servidor simulado. */
export async function demoFetch(url: string, init: RequestInit = {}): Promise<Response> {
  if (init.signal?.aborted) throw new DOMException('Aborted', 'AbortError')
  const entrada = new Headers(init.headers)
  const correlacao = entrada.get('X-Correlation-Id')
  const metodo = (init.method ?? 'GET').toUpperCase()
  const u = new URL(url, 'http://demo.local')
  const instancia = u.pathname
  try {
    await latencia()
    const m = /^.*?\/(web|admin|mobile)\/v1(\/.*)?$/.exec(u.pathname)
    const area = m?.[1]
    const caminho = (m?.[2] ?? '/').replace(/\/+$/, '') || '/'
    const b = obterBanco()
    const alvo = area === 'web' || area === 'admin' ? TODAS.find((r) => r.area === area && r.metodo === metodo && r.re.test(caminho)) : undefined

    if (!alvo) {
      // Endpoint que a demonstração não implementa: leitura devolve página vazia; escrita avisa com clareza.
      if (metodo === 'GET') return responder(paginaVazia(), correlacao)
      throw new ProblemaDemo(503, 'unavailable-in-demo', 'Indisponível na demonstração', 'Esta ação não está disponível na demonstração.')
    }

    let usuario = ANONIMO
    if (!alvo.publica) {
      const t = lerToken(/^Bearer\s+(\S+)$/i.exec(entrada.get('Authorization') ?? '')?.[1], 'demo')
      const achado = t && t.expira > Date.now() ? b.users.find((x) => x.id === t.userId) : undefined
      if (!achado || achado.status !== 'ACTIVE') throw new ProblemaDemo(401, 'unauthorized', 'Não autenticado', 'Sua sessão expirou. Entre novamente.')
      usuario = achado
    }

    let corpo: any = {}
    if (typeof init.body === 'string' && init.body) {
      try {
        corpo = JSON.parse(init.body)
      } catch {
        throw new ProblemaDemo(400, 'malformed-json', 'Corpo inválido', 'O corpo da requisição não é um JSON válido.')
      }
    }

    const grupos = (alvo.re.exec(caminho) ?? []).slice(1).map((s) => decodeURIComponent(s))
    const ctx: Ctx = { b, u: usuario, q: consultaDe(u.searchParams), p: grupos, corpo, agora: new Date(), area: alvo.area }
    const resultado = alvo.h(ctx)
    if (metodo !== 'GET') salvar()
    return responder(resultado, correlacao)
  } catch (e) {
    if (e instanceof ProblemaDemo) return problema(e, instancia, correlacao)
    console.error('[demo] erro inesperado no servidor simulado', e)
    return problema(new ProblemaDemo(500, 'internal-error', 'Erro na demonstração', 'Algo deu errado no ambiente de demonstração. Tente "Restaurar dados da demonstração".'), instancia, correlacao)
  }
}

if (typeof window !== 'undefined') window.addEventListener('pagehide', gravarAgora)
