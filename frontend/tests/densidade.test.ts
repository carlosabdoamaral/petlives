import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'

const css = readFileSync(resolve(__dirname, '../src/styles/tokens.css'), 'utf-8')

/** Valor de um token no bloco `:root` base (antes dos @media). */
function tokenBase(nome: string): string | undefined {
  const base = css.slice(0, css.indexOf('/* Ponteiro grosso'))
  return new RegExp(`${nome}:\\s*([^;]+);`).exec(base)?.[1].trim()
}
/** Bloco do `@media (max-width: 899px)` com a escala mobile. */
const mobile = css.slice(css.indexOf('@media (max-width: 899px)'))
function tokenMobile(nome: string): string | undefined {
  return new RegExp(`${nome}:\\s*([^;]+);`).exec(mobile)?.[1].trim()
}

// Guarda de densidade (feedback "layout grande demais"): se alguém subir esses valores de novo, o teste avisa.
describe('tokens de densidade', () => {
  it('escala tipográfica enxuta no desktop e no mobile', () => {
    expect(tokenBase('--fs-h1')).toBe('32px')
    expect(tokenBase('--fs-h2')).toBe('22px')
    expect(tokenBase('--fs-kpi')).toBe('36px')
    expect(tokenBase('--fs-body')).toBe('16px')
    expect(tokenMobile('--fs-h1')).toBe('26px')
    expect(tokenMobile('--fs-h2')).toBe('20px')
  })

  it('controles: campo 44, botões 40/44, pílulas 40 (44 em toque)', () => {
    expect(tokenBase('--field-h')).toBe('44px')
    expect(tokenBase('--btn-h-md')).toBe('40px')
    expect(tokenBase('--btn-h-lg')).toBe('44px')
    expect(tokenBase('--pill-h')).toBe('40px')
    const toque = css.slice(css.indexOf('@media (pointer: coarse)'), css.indexOf('/* Mobile (<900 px)'))
    expect(toque).toContain('--pill-h: 44px')
    expect(toque).toContain('--btn-h-sm: 44px')
  })

  it('espaçamento: respiro lateral 32 (16 no mobile), cartão 20/24 (16), menu 232', () => {
    expect(tokenBase('--page-pad-x')).toBe('32px')
    expect(tokenMobile('--page-pad-x')).toBe('16px')
    expect(tokenBase('--card-padding')).toBe('20px 24px')
    expect(tokenMobile('--card-padding')).toBe('16px')
    expect(tokenBase('--sidebar-width')).toBe('232px')
    expect(tokenBase('--radius-card')).toBe('20px')
  })
})

function simularMedia(estreita: boolean): void {
  vi.stubGlobal('matchMedia', (consulta: string) => ({
    matches: estreita && consulta.includes('899px'),
    media: consulta,
    addEventListener: () => undefined,
    removeEventListener: () => undefined,
  }))
}

describe('GrupoFiltros', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('em tela larga mostra o conteúdo direto, sem botão', () => {
    simularMedia(false)
    const w = mount(GrupoFiltros, { slots: { default: '<select aria-label="Local" />' } })
    expect(w.find('button.alternar').exists()).toBe(false)
    expect(w.find('select').isVisible()).toBe(true)
  })

  it('em tela estreita vira disclosure "Filtros" fechado, com contador de ativos', async () => {
    simularMedia(true)
    const w = mount(GrupoFiltros, { props: { ativos: 2 }, slots: { default: '<select aria-label="Local" />' }, attachTo: document.body })
    await w.vm.$nextTick()
    const botao = w.find('button.alternar')
    expect(botao.exists()).toBe(true)
    expect(botao.attributes('aria-expanded')).toBe('false')
    expect(botao.text()).toContain('Filtros')
    expect(botao.text()).toContain('2')
    expect(w.find('select').exists()).toBe(true)
    expect(w.find('.conteudo').isVisible()).toBe(false)
    await botao.trigger('click')
    expect(botao.attributes('aria-expanded')).toBe('true')
    expect(w.find('.conteudo').isVisible()).toBe(true)
    w.unmount()
  })
})
