import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import BarraAcoes from '@/components/ui/BarraAcoes.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import MensagemErro from '@/components/ui/MensagemErro.vue'
import Migalhas from '@/components/ui/Migalhas.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import ToastHost from '@/components/ui/ToastHost.vue'
import { criarRouter } from '@/router'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { TokenResponse, UserMe } from '@/types/usuario'

let aberto: VueWrapper | null = null
afterEach(() => {
  aberto?.unmount()
  aberto = null
  document.body.innerHTML = ''
  document.body.className = ''
  document.body.removeAttribute('style')
  vi.unstubAllGlobals()
  LayoutStore.recriar()
})

describe('componentes compartilhados da auditoria de layout', () => {
  it('Migalhas: última migalha é a página atual e as anteriores são links', () => {
    const w = mount(Migalhas, {
      props: { migalhas: [{ rotulo: 'Animais', para: '/animais' }, { rotulo: 'Thor' }] },
      global: { stubs: { RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' } } },
    })
    expect(w.find('nav').attributes('aria-label')).toBe('Você está em')
    expect(w.find('a').attributes('href')).toBe('/animais')
    expect(w.find('[aria-current="page"]').text()).toBe('Thor')
  })

  it('MensagemErro: ícone + texto, role alert (e sem alerta quando pedido)', () => {
    const w = mount(MensagemErro, { slots: { default: 'Informe o resultado.' } })
    expect(w.attributes('role')).toBe('alert')
    expect(w.find('svg').exists()).toBe(true)
    expect(w.text()).toBe('Informe o resultado.')
    expect(mount(MensagemErro, { props: { semAlerta: true }, slots: { default: 'x' } }).attributes('role')).toBeUndefined()
  })

  it('EstadoErro anuncia a falha com role alert', () => {
    expect(mount(EstadoErro, { props: { mensagem: 'Falhou' } }).attributes('role')).toBe('alert')
  })

  it('BarraAcoes marca o body (toast sobe acima dela) enquanto está montada', () => {
    const w = mount(BarraAcoes, { slots: { default: '<button>Salvar</button>' }, attachTo: document.body })
    expect(document.body.classList.contains('com-barra-acoes')).toBe(true)
    expect(document.body.style.getPropertyValue('--action-bar-height')).toMatch(/px$/)
    expect(w.attributes('role')).toBe('group')
    w.unmount()
    expect(document.body.classList.contains('com-barra-acoes')).toBe(false)
    expect(document.body.style.getPropertyValue('--action-bar-height')).toBe('')
  })

  it('ToastHost: cada aviso tem botão "Fechar aviso" que emite fechar com o id', async () => {
    const w = mount(ToastHost, { props: { avisos: [{ id: 7, texto: 'Salvo.', rotuloAcao: null, aoAcionar: null }] } })
    await w.find('button[aria-label="Fechar aviso"]').trigger('click')
    expect(w.emitted('fechar')?.[0]).toEqual([7])
  })

  it('ControleSegmentado em modo abas aponta para o painel com aria-controls', () => {
    const w = mount(ControleSegmentado, { props: { opcoes: [{ valor: 'a', rotulo: 'A' }, { valor: 'b', rotulo: 'B' }], modelValue: 'a', rotulo: 'Situação', modo: 'abas', controla: 'meu-painel' } })
    expect(w.findAll('[role="tab"]').every((t) => t.attributes('aria-controls') === 'meu-painel')).toBe(true)
    const radio = mount(ControleSegmentado, { props: { opcoes: [{ valor: 'a', rotulo: 'A' }], modelValue: 'a', rotulo: 'x', controla: 'meu-painel' } })
    expect(radio.find('[role="radio"]').attributes('aria-controls')).toBeUndefined()
  })
})

describe('TabelaCrud: região rolável e menu "…" por teclado', () => {
  const colunas = [{ chave: 'name', rotulo: 'Nome', titulo: true }]
  const linhas = [{ id: '1', name: 'Golden', active: true }]

  it('a tabela fica numa região focável e rotulada', () => {
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças' } })
    const regiao = w.find('[role="region"]')
    expect(regiao.attributes('tabindex')).toBe('0')
    expect(regiao.attributes('aria-label')).toBe('Tabela Raças')
    expect(regiao.find('table').exists()).toBe(true)
  })

  it('abrir leva o foco ao 1º item, setas navegam e Esc devolve o foco ao botão', async () => {
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças' }, attachTo: document.body })
    aberto = w
    const mais = w.find('button.mais')
    await mais.trigger('click')
    await flushPromises()
    const itens = w.findAll('[role="menuitem"]')
    expect(itens.length).toBeGreaterThanOrEqual(2)
    expect(document.activeElement).toBe(itens[0].element)
    await w.find('[role="menu"]').trigger('keydown', { key: 'ArrowDown' })
    expect(document.activeElement).toBe(itens[1].element)
    await w.find('[role="menu"]').trigger('keydown', { key: 'ArrowUp' })
    expect(document.activeElement).toBe(itens[0].element)
    await w.find('section').trigger('keydown', { key: 'Escape' })
    expect(w.find('[role="menu"]').exists()).toBe(false)
    expect(document.activeElement).toBe(mais.element)
  })

  it('o menu usa posição fixa (não é cortado pela rolagem da tabela)', async () => {
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças' }, attachTo: document.body })
    aberto = w
    await w.find('button.mais').trigger('click')
    expect((w.find('[role="menu"]').element as HTMLElement).style.position).toBe('fixed')
  })
})

const usuario = (): UserMe => ({
  id: 'u1',
  name: 'Dra. Helena Bortolini',
  email: 'helena@unisul.br',
  profile: 'VET',
  tutorId: null,
  companies: [],
  addresses: [],
  effectiveScope: { global: false, companyIds: [], addressIds: [] },
  counters: { openSyncConflicts: 0 },
  displaySubtitle: 'Veterinária · Unisul',
})
const tokens = (): TokenResponse => ({
  accessToken: 'a1',
  accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(),
  refreshToken: 'r1',
  refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  user: usuario(),
})

describe('layout principal: foco no título e largura do menu', () => {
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
    aberto = mount(App, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
    return router
  }

  it('ao trocar de página o foco vai para o H1 (tabindex -1)', async () => {
    const router = await abrir()
    await router.push('/agenda')
    await flushPromises()
    const h1 = document.querySelector('main#conteudo h1') as HTMLElement
    expect(h1).not.toBeNull()
    expect(h1.getAttribute('tabindex')).toBe('-1')
    expect(document.activeElement).toBe(h1)
  })

  it('o body recebe menu-recolhido conforme o estado do menu', async () => {
    await abrir()
    expect(document.body.classList.contains('com-menu-lateral')).toBe(true)
    LayoutStore.instancia.definirRecolhido(true)
    await flushPromises()
    expect(document.body.classList.contains('menu-recolhido')).toBe(true)
    LayoutStore.instancia.definirRecolhido(false)
    await flushPromises()
    expect(document.body.classList.contains('menu-recolhido')).toBe(false)
    // Sem o layout (login), as classes somem e o toast fica centralizado na janela.
    aberto!.unmount()
    aberto = null
    expect(document.body.classList.contains('com-menu-lateral')).toBe(false)
    expect(document.body.classList.contains('menu-recolhido')).toBe(false)
  })
})
