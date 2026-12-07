import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { criarRouter } from '@/router'
import { decidirNavegacao, type EntradaGuarda } from '@/router/guarda'
import { SessaoStore } from '@/stores/SessaoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import type { TokenResponse, UserMe } from '@/types/usuario'

const usuario = (perfil: UserMe['profile'], conflitos = 3): UserMe => ({
  id: 'u1',
  name: 'Dra. Helena Bortolini',
  email: 'helena@unisul.br',
  profile: perfil,
  tutorId: perfil === 'TUTOR' ? 't1' : null,
  companies: [],
  addresses: [],
  effectiveScope: { global: perfil === 'ADMIN', companyIds: [], addressIds: [] },
  counters: { openSyncConflicts: conflitos },
  displaySubtitle: 'Veterinária · Unisul',
})
const tokens = (perfil: UserMe['profile'], conflitos = 3): TokenResponse => ({
  accessToken: 'a1',
  accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(),
  refreshToken: 'r1',
  refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  user: usuario(perfil, conflitos),
})
const json = (c: unknown): Response => new Response(JSON.stringify(c), { status: 200, headers: { 'Content-Type': 'application/json' } })

let app: VueWrapper | null = null
beforeEach(() => {
  localStorage.clear()
  LayoutStore.instancia.limpar()
})
afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

async function abrir(perfil: UserMe['profile'], caminho: string, conflitos = 3) {
  // Só /auth responde com tokens; as telas (painel etc.) recebem erro 500 e mostram o estado de erro.
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: unknown) =>
      String(url).includes('/auth/')
        ? json(tokens(perfil, conflitos))
        : new Response(JSON.stringify({ status: 500, title: 'Erro' }), { status: 500, headers: { 'Content-Type': 'application/problem+json' } }),
    ),
  )
  const sessao = SessaoStore.recriar()
  await sessao.entrar('x@y.com', 'senha-longa-123')
  const router = criarRouter(createMemoryHistory())
  await router.push(caminho)
  await router.isReady()
  app = mount(App, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return { router, sessao }
}

describe('layout principal (design 2A)', () => {
  it('veterinário: menu, contador terracota, cartão do usuário e idioma', async () => {
    await abrir('VET', '/')
    const nav = app!.find('nav[aria-label="Principal"]')
    expect(nav.findAll('a').map((a) => a.find('.rotulo').text())).toEqual(['Painel', 'Animais', 'Atendimentos', 'Agenda', 'Avaliação ambiental', 'Sincronização', 'Relatórios', 'Catálogos', 'Tutores'])
    const painel = nav.findAll('a')[0]
    expect(painel.attributes('aria-current')).toBe('page')
    const sync = nav.findAll('a')[5]
    expect(sync.attributes('aria-label')).toBe('Sincronização, 3 conflitos')
    expect(sync.find('.contador').text()).toBe('3')
    const lateral = app!.find('aside')
    expect(lateral.text()).toContain('PetLives')
    expect(lateral.text()).toContain('Dra. Helena Bortolini')
    expect(lateral.text()).toContain('HB')
    expect(lateral.text()).toContain('Idioma: Português (Brasil)')
    expect(app!.find('main#conteudo h1').text()).toBe('Hoje')
  })

  it('contador some quando zero; observador não vê Sincronização e tem selo Somente leitura', async () => {
    await abrir('OBSERVER', '/', 0)
    expect(app!.text()).not.toContain('Sincronização')
    expect(app!.find('aside').text()).toContain('Somente leitura')
    expect(app!.find('.contador').exists()).toBe(false)
  })

  it('administrador vê o grupo Cadastros', async () => {
    await abrir('ADMIN', '/cadastros/usuarios')
    expect(app!.find('#grupo-cadastros').text()).toBe('Cadastros')
    const ativo = app!.findAll('a.ativo')
    expect(ativo.map((a) => a.text())).toEqual(['Usuários e vínculos'])
    expect(app!.find('main h1').text()).toBe('Usuários e vínculos')
  })

  it('botão Menu controla a gaveta com aria-expanded', async () => {
    await abrir('VET', '/')
    const botao = app!.find('.botao-menu')
    expect(botao.attributes('aria-expanded')).toBe('false')
    await botao.trigger('click')
    expect(botao.attributes('aria-expanded')).toBe('true')
    expect(app!.find('aside').classes()).toContain('aberta')
    await app!.find('.cortina').trigger('click')
    expect(app!.find('aside').classes()).not.toContain('aberta')
  })
})

describe('guard de rotas (integrado)', () => {
  it('sem sessão vai para /entrar com volta', async () => {
    vi.stubGlobal('fetch', vi.fn())
    SessaoStore.recriar()
    const router = criarRouter(createMemoryHistory())
    await router.push('/animais/abc?aba=vacinas')
    expect(router.currentRoute.value.name).toBe('entrar')
    expect(router.currentRoute.value.query.volta).toBe('/animais/abc?aba=vacinas')
  })

  it('observador em /animais/:id/atendimentos/novo vai para /sem-permissao', async () => {
    const { router } = await abrir('OBSERVER', '/animais/abc/atendimentos/novo')
    expect(router.currentRoute.value.name).toBe('semPermissao')
    expect(app!.text()).toContain('Você não tem acesso a esta área.')
  })

  it('tutor em / vai para /meus-animais e vê só o menu dele', async () => {
    const { router } = await abrir('TUTOR', '/')
    expect(router.currentRoute.value.path).toBe('/meus-animais')
    expect(app!.find('nav').findAll('a').map((a) => a.text())).toEqual(['Meus animais', 'Minha conta'])
  })

  it('slug de catálogo inexistente cai na página não encontrada', async () => {
    const { router } = await abrir('ADMIN', '/cadastros/catalogos/inexistente')
    expect(router.currentRoute.value.name).toBe('naoEncontrado')
  })
})

describe('decidirNavegacao', () => {
  const base: EntradaGuarda = { nome: 'painel', fullPath: '/', params: {}, meta: {}, autenticado: true, perfil: 'VET' }
  it('já autenticado em /entrar vai para a rota inicial ou volta segura', () => {
    expect(decidirNavegacao({ ...base, nome: 'entrar', meta: { publica: true } })).toBe('/')
    expect(decidirNavegacao({ ...base, nome: 'entrar', meta: { publica: true }, perfil: 'TUTOR' })).toBe('/meus-animais')
    expect(decidirNavegacao({ ...base, nome: 'entrar', meta: { publica: true } }, '/agenda')).toBe('/agenda')
    expect(decidirNavegacao({ ...base, nome: 'entrar', meta: { publica: true } }, '//evil.com')).toBe('/')
  })
  it('tutor na ficha vai para a ficha dele', () => {
    expect(decidirNavegacao({ ...base, nome: 'fichaAnimal', perfil: 'TUTOR', params: { id: 'a 1' }, meta: { perfis: ['ADMIN', 'VET', 'OBSERVER'] } })).toBe('/meus-animais/a%201')
  })
})
