import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import { criarRouter } from '@/router'
import { CHAVE_LAYOUT, LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { TokenResponse, UserMe } from '@/types/usuario'

/** matchMedia simulado: `compacta` diz se a consulta de menu compacto (< 1200 px) casa; `emitir` dispara o evento de mudança. */
function simularLargura(compacta: boolean) {
  const ouvintes = new Set<() => void>()
  const estado = { compacta }
  vi.stubGlobal(
    'matchMedia',
    vi.fn((consulta: string) => ({
      get matches() {
        return consulta.includes('1199') ? estado.compacta : false
      },
      media: consulta,
      addEventListener: (_: string, f: () => void) => ouvintes.add(f),
      removeEventListener: (_: string, f: () => void) => ouvintes.delete(f),
    })),
  )
  return {
    emitir(novaCompacta: boolean) {
      estado.compacta = novaCompacta
      ouvintes.forEach((f) => f())
    },
  }
}

const usuario = (): UserMe => ({
  id: 'u1',
  name: 'Dra. Helena Bortolini',
  email: 'helena@unisul.br',
  profile: 'VET',
  tutorId: null,
  companies: [],
  addresses: [],
  effectiveScope: { global: false, companyIds: [], addressIds: [] },
  counters: { openSyncConflicts: 3 },
  displaySubtitle: 'Veterinária · Unisul',
})
const tokens = (): TokenResponse => ({
  accessToken: 'a1',
  accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(),
  refreshToken: 'r1',
  refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  user: usuario(),
})

let app: VueWrapper | null = null
beforeEach(() => {
  localStorage.clear()
})
afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
  LayoutStore.recriar()
})

async function abrir() {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: unknown) =>
      String(url).includes('/auth/')
        ? new Response(JSON.stringify(tokens()), { status: 200, headers: { 'Content-Type': 'application/json' } })
        : new Response(JSON.stringify({ status: 500, title: 'Erro' }), { status: 500, headers: { 'Content-Type': 'application/problem+json' } }),
    ),
  )
  await SessaoStore.recriar().entrar('x@y.com', 'senha-longa-123')
  const router = criarRouter(createMemoryHistory())
  await router.push('/')
  await router.isReady()
  app = mount(App, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

describe('LayoutStore: menu recolhido', () => {
  it('sem escolha salva, tela larga começa expandida', () => {
    simularLargura(false)
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(false)
  })

  it('sem escolha salva, abaixo de 1200 px começa recolhido', () => {
    simularLargura(true)
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(true)
  })

  it('alternar grava a escolha em petlives.layout.v1', () => {
    simularLargura(false)
    const layout = LayoutStore.recriar()
    layout.alternarRecolhido()
    expect(layout.estado.menuRecolhido).toBe(true)
    expect(JSON.parse(localStorage.getItem(CHAVE_LAYOUT)!)).toEqual({ menuRecolhido: true })
    layout.alternarRecolhido()
    expect(JSON.parse(localStorage.getItem(CHAVE_LAYOUT)!)).toEqual({ menuRecolhido: false })
  })

  it('a escolha salva vence a largura da tela, nos dois sentidos', () => {
    simularLargura(true)
    localStorage.setItem(CHAVE_LAYOUT, JSON.stringify({ menuRecolhido: false }))
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(false)
    simularLargura(false)
    localStorage.setItem(CHAVE_LAYOUT, JSON.stringify({ menuRecolhido: true }))
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(true)
  })

  it('valor salvo inválido é ignorado e cai no padrão pela largura', () => {
    simularLargura(true)
    localStorage.setItem(CHAVE_LAYOUT, JSON.stringify({ menuRecolhido: 'sim' }))
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(true)
    localStorage.setItem(CHAVE_LAYOUT, '{não é json')
    expect(LayoutStore.recriar().estado.menuRecolhido).toBe(true)
  })

  it('sem escolha explícita acompanha a largura; depois de escolher, não acompanha mais', () => {
    const largura = simularLargura(false)
    const layout = LayoutStore.recriar()
    largura.emitir(true)
    expect(layout.estado.menuRecolhido).toBe(true)
    largura.emitir(false)
    expect(layout.estado.menuRecolhido).toBe(false)
    layout.definirRecolhido(false)
    largura.emitir(true)
    expect(layout.estado.menuRecolhido).toBe(false)
  })

  it('limpar (logout) não apaga a preferência do menu', () => {
    simularLargura(false)
    const layout = LayoutStore.recriar()
    layout.definirRecolhido(true)
    layout.limpar()
    expect(layout.estado.menuRecolhido).toBe(true)
  })
})

describe('layout principal: botão de recolher o menu', () => {
  it('expandido: botão "Recolher menu" com aria-expanded true e sem títulos nos itens', async () => {
    simularLargura(false)
    LayoutStore.recriar()
    await abrir()
    const botao = app!.find('button.alternar-menu')
    expect(botao.attributes('aria-label')).toBe('Recolher menu')
    expect(botao.attributes('aria-expanded')).toBe('true')
    expect(botao.attributes('aria-controls')).toBe('menu-lateral')
    expect(app!.find('aside').classes()).not.toContain('recolhida')
    expect(app!.find('nav a[href="/animais"]').attributes('title')).toBeUndefined()
  })

  it('clicar recolhe: aria-expanded false, rótulo "Expandir menu", títulos nos itens e contador mantido', async () => {
    simularLargura(false)
    LayoutStore.recriar()
    await abrir()
    await app!.find('button.alternar-menu').trigger('click')
    const botao = app!.find('button.alternar-menu')
    expect(botao.attributes('aria-label')).toBe('Expandir menu')
    expect(botao.attributes('aria-expanded')).toBe('false')
    expect(app!.find('aside').classes()).toContain('recolhida')

    const itens = app!.findAll('nav[aria-label="Principal"] a')
    expect(itens[1].attributes('title')).toBe('Animais')
    // Item com contador: o título leva o número de conflitos e o selo continua no DOM.
    const sync = itens.find((a) => a.find('.rotulo').text() === 'Sincronização')!
    expect(sync.attributes('title')).toBe('Sincronização, 3 conflitos')
    expect(sync.find('.contador').text()).toBe('3')
    // Rótulo, nome do usuário e Sair seguem no DOM (nome acessível); só ficam fora da tela por CSS.
    expect(itens[1].find('.rotulo').text()).toBe('Animais')
    expect(app!.find('.usuario').attributes('title')).toContain('Dra. Helena Bortolini')
    expect(app!.find('.usuario').text()).toContain('HB')
    expect(app!.find('button.sair').attributes('title')).toBe('Sair')
    expect(app!.find('main#conteudo').exists()).toBe(true)
  })

  it('o foco permanece no botão ao alternar e expandir volta ao estado inicial', async () => {
    simularLargura(false)
    LayoutStore.recriar()
    await abrir()
    const botao = app!.find('button.alternar-menu')
    ;(botao.element as HTMLElement).focus()
    await botao.trigger('click')
    expect(document.activeElement).toBe(botao.element)
    await botao.trigger('click')
    expect(app!.find('button.alternar-menu').attributes('aria-label')).toBe('Recolher menu')
    expect(app!.find('aside').classes()).not.toContain('recolhida')
    expect(app!.find('nav a[href="/animais"]').attributes('title')).toBeUndefined()
  })

  it('a escolha persiste: novo carregamento da página abre recolhido', async () => {
    simularLargura(false)
    LayoutStore.recriar()
    const router = await abrir()
    await app!.find('button.alternar-menu').trigger('click')
    app!.unmount()
    LayoutStore.recriar() // simula recarregar a página: lê de novo do localStorage
    app = mount(App, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
    expect(app!.find('aside').classes()).toContain('recolhida')
    expect(app!.find('button.alternar-menu').attributes('aria-expanded')).toBe('false')
  })

  it('abaixo de 1200 px abre recolhido por padrão', async () => {
    simularLargura(true)
    LayoutStore.recriar()
    await abrir()
    expect(app!.find('aside').classes()).toContain('recolhida')
  })
})
