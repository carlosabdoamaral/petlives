import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { CHAVE_SESSAO, SessaoStore, lerSessaoGuardada } from '@/stores/SessaoStore'
import type { TokenResponse, UserMe } from '@/types/usuario'

const usuario = (perfil: UserMe['profile'] = 'VET'): UserMe => ({
  id: 'u1',
  name: 'Dra. Helena Bortolini',
  email: 'helena@unisul.br',
  profile: perfil,
  tutorId: null,
  companies: [{ id: 'c1', name: 'Unisul' }],
  addresses: [],
  effectiveScope: { global: false, companyIds: ['c1'], addressIds: [] },
  counters: { openSyncConflicts: 3 },
  displaySubtitle: 'Veterinária · Unisul',
})
const tokens = (perfil: UserMe['profile'] = 'VET'): TokenResponse => ({
  accessToken: 'acesso1',
  accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(),
  refreshToken: 'refresh1',
  refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  user: usuario(perfil),
})
const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })

beforeEach(() => localStorage.clear())
afterEach(() => vi.unstubAllGlobals())

describe('lerSessaoGuardada: validação campo a campo', () => {
  it('storage vazio ou JSON quebrado não lança', () => {
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: null })
    localStorage.setItem(CHAVE_SESSAO, '{quebrado')
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: null })
    localStorage.setItem(CHAVE_SESSAO, '[1,2]')
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: null })
  })

  it('descarta só o par inválido e aceita o outro', () => {
    localStorage.setItem(CHAVE_SESSAO, JSON.stringify({ accessToken: 123, accessTokenExpiresAt: 99, refreshToken: 'r', refreshTokenExpiresAt: 1_900_000_000_000 }))
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: { token: 'r', expiraEm: 1_900_000_000_000 } })
    localStorage.setItem(CHAVE_SESSAO, JSON.stringify({ accessToken: 'a b', accessTokenExpiresAt: 5, refreshToken: 'r', refreshTokenExpiresAt: 'amanhã' }))
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: null })
    localStorage.setItem(CHAVE_SESSAO, JSON.stringify({ accessToken: 'x'.repeat(5000), accessTokenExpiresAt: 5, refreshToken: '', refreshTokenExpiresAt: 5 }))
    expect(lerSessaoGuardada()).toEqual({ acesso: null, refresh: null })
  })
})

describe('SessaoStore', () => {
  it('entrar guarda só tokens, expõe perfil, escopo e permissões e devolve a rota inicial', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json(tokens('VET'))))
    const s = SessaoStore.recriar()
    await s.pronta
    expect(s.autenticado).toBe(false)
    const rota = await s.entrar('helena@unisul.br', 'segredo12345')
    expect(rota).toBe('/')
    expect(s.perfil).toBe('VET')
    expect(s.escopo?.global).toBe(false)
    expect(s.conflitosAbertos).toBe(3)
    expect(s.iniciais).toBe('HB')
    expect(s.pode('atendimento.registrar')).toBe(true)
    expect(s.pode('usuarios.gerenciar')).toBe(false)
    const guardado = JSON.parse(localStorage.getItem(CHAVE_SESSAO) as string)
    expect(Object.keys(guardado).sort()).toEqual(['accessToken', 'accessTokenExpiresAt', 'refreshToken', 'refreshTokenExpiresAt'])
  })

  it('tutor vai para /meus-animais depois do login', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json(tokens('TUTOR'))))
    const s = SessaoStore.recriar()
    expect(await s.entrar('t@x.com', 'segredo12345')).toBe('/meus-animais')
  })

  it('restaura a sessão guardada buscando /me', async () => {
    localStorage.setItem(
      CHAVE_SESSAO,
      JSON.stringify({ accessToken: 'acesso1', accessTokenExpiresAt: Date.now() + 3_600_000, refreshToken: 'refresh1', refreshTokenExpiresAt: Date.now() + 86_400_000 }),
    )
    const f = vi.fn(async (_url: unknown) => json(usuario('OBSERVER')))
    vi.stubGlobal('fetch', f)
    const s = SessaoStore.recriar()
    await s.pronta
    expect(s.autenticado).toBe(true)
    expect(s.ehSomenteLeitura).toBe(true)
    expect(String(f.mock.calls[0][0])).toBe('/api/web/v1/me')
  })

  it('refresh vencido no storage: limpa tudo sem chamar a API', async () => {
    localStorage.setItem(
      CHAVE_SESSAO,
      JSON.stringify({ accessToken: 'a', accessTokenExpiresAt: 1, refreshToken: 'r', refreshTokenExpiresAt: Date.now() - 1000 }),
    )
    const f = vi.fn()
    vi.stubGlobal('fetch', f)
    const s = SessaoStore.recriar()
    await s.pronta
    expect(s.autenticado).toBe(false)
    expect(f).not.toHaveBeenCalled()
    expect(localStorage.getItem(CHAVE_SESSAO)).toBeNull()
  })

  it('acesso vencido com refresh válido: renova antes de buscar /me', async () => {
    localStorage.setItem(
      CHAVE_SESSAO,
      JSON.stringify({ accessToken: 'velho', accessTokenExpiresAt: Date.now() - 1000, refreshToken: 'refresh0', refreshTokenExpiresAt: Date.now() + 86_400_000 }),
    )
    const f = vi.fn(async (url: unknown) => (String(url).endsWith('/auth/refresh') ? json(tokens('ADMIN')) : json(usuario('ADMIN'))))
    vi.stubGlobal('fetch', f)
    const s = SessaoStore.recriar()
    await s.pronta
    expect(s.perfil).toBe('ADMIN')
    expect(String(f.mock.calls[0][0])).toContain('/auth/refresh')
  })

  it('sair limpa estado e storage', async () => {
    vi.stubGlobal('fetch', vi.fn(async (url: unknown) => (String(url).endsWith('/auth/logout') ? new Response(null, { status: 204 }) : json(tokens()))))
    const s = SessaoStore.recriar()
    await s.entrar('a@b.com', 'segredo12345')
    await s.sair()
    expect(s.autenticado).toBe(false)
    expect(localStorage.getItem(CHAVE_SESSAO)).toBeNull()
  })

  it('refresh recusado no meio do uso marca a sessão como expirada', async () => {
    let n = 0
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: unknown) => {
        const u = String(url)
        if (u.endsWith('/auth/login')) return json(tokens())
        if (u.endsWith('/auth/refresh')) return json({ type: 'urn:petlives:problem:invalid-refresh-token', title: 'Sessão inválida', status: 401 }, 401)
        n++
        return json({ title: 'Não autenticado', status: 401 }, 401)
      }),
    )
    const s = SessaoStore.recriar()
    await s.entrar('a@b.com', 'segredo12345')
    const { apiWeb } = await import('@/services/api')
    await apiWeb.obter('/animals').catch(() => undefined)
    expect(n).toBe(1)
    expect(s.autenticado).toBe(false)
    expect(s.estado.expirada).toBe(true)
  })
})
