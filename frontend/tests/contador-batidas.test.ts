import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import ContadorBatidas from '@/components/atendimento/ContadorBatidas.vue'

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

const botaoUsar = (w: ReturnType<typeof mount>) => w.findAll('button').find((b) => b.text() === 'Usar valor')!

describe('ContadorBatidas', () => {
  it('projeta com o tempo decorrido (60 ÷ segundos), nunca com a janela, e grava os segundos reais', async () => {
    const w = mount(ContadorBatidas)
    const toque = w.get('button.toque')
    await w.findAll('[role="radio"]').find((b) => b.text().includes('FR'))!.trigger('click')
    // FR padrão: janela de 30 s em pets
    expect(w.findAll('[role="radio"]').find((b) => b.text() === '30 s')!.attributes('aria-checked')).toBe('true')

    for (let i = 0; i < 6; i++) await toque.trigger('click')
    vi.advanceTimersByTime(7000)
    await w.vm.$nextTick()
    expect(w.text()).toContain('00:07')
    // 6 × 60 ÷ 7 ≈ 51 (e não 6 × 2 = 12)
    expect(w.get('.projecao').text()).toBe('6 × 60 ÷ 7 s = 51 mpm (parcial)')
    // menos de 10 s: "Usar valor" bloqueado, com motivo visível
    expect(botaoUsar(w).attributes('aria-disabled')).toBe('true')
    expect(w.get('.aguarde').text()).toContain('10 s')
    await botaoUsar(w).trigger('click')
    expect(w.emitted('usar')).toBeUndefined()

    vi.advanceTimersByTime(5000)
    await w.vm.$nextTick()
    for (let i = 0; i < 4; i++) await toque.trigger('click')
    expect(w.get('.projecao').text()).toBe('10 × 60 ÷ 12 s = 50 mpm (parcial)')
    expect(botaoUsar(w).attributes('aria-disabled')).not.toBe('true')
    await botaoUsar(w).trigger('click')
    expect(w.emitted('usar')![0][0]).toEqual({ modo: 'FR', valor: 50, janelaSeg: 30, segundos: 12, toques: 10 })
  })

  it('encerra a janela de 15 s, projeta pela janela inteira e ignora toques depois disso', async () => {
    const w = mount(ContadorBatidas)
    const toque = w.get('button.toque')
    await toque.trigger('click')
    await toque.trigger('click')
    vi.advanceTimersByTime(16_000)
    await w.vm.$nextTick()
    await toque.trigger('click')
    expect(w.get('.numero').text()).toBe('2')
    expect(w.get('.projecao').text()).toBe('2 × 60 ÷ 15 s = 8 bpm')
    expect(w.emitted('contando')!.at(-1)).toEqual([null])
    await botaoUsar(w).trigger('click')
    expect(w.emitted('usar')![0][0]).toEqual({ modo: 'FC', valor: 8, janelaSeg: 15, segundos: 15, toques: 2 })
  })

  it('FR de grande animal usa janela padrão de 60 s e a FC volta para 15 s', async () => {
    const w = mount(ContadorBatidas, { props: { especie: 'EQUINE' } })
    const janela = (t: string) => w.findAll('[role="radio"]').find((b) => b.text() === t)!.attributes('aria-checked')
    expect(janela('15 s')).toBe('true')
    await w.findAll('[role="radio"]').find((b) => b.text().includes('FR'))!.trigger('click')
    expect(janela('60 s')).toBe('true')
    await w.findAll('[role="radio"]').find((b) => b.text().includes('FC'))!.trigger('click')
    expect(janela('15 s')).toBe('true')
  })

  it('zerar limpa a contagem', async () => {
    const w = mount(ContadorBatidas)
    await w.get('button.toque').trigger('click')
    await w.findAll('button').find((b) => b.text() === 'Zerar')!.trigger('click')
    expect(w.get('.numero').text()).toBe('0')
    expect(w.get('.cronometro').text()).toBe('00:00')
  })

  it('tecla Espaço conta como toque', async () => {
    const w = mount(ContadorBatidas)
    await w.get('button.toque').trigger('keydown', { key: ' ' })
    expect(w.get('.numero').text()).toBe('1')
  })
})
