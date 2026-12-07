import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import ContadorBatidas from '@/components/atendimento/ContadorBatidas.vue'

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

describe('ContadorBatidas', () => {
  it('conta toques, mostra a projeção parcial e emite o valor por minuto', async () => {
    const w = mount(ContadorBatidas)
    const toque = w.get('button.toque')
    // FR por padrão? Troca para FR (respirações)
    await w.findAll('[role="radio"]').find((b) => b.text().includes('FR'))!.trigger('click')

    for (let i = 0; i < 6; i++) await toque.trigger('click')
    vi.advanceTimersByTime(9000)
    await w.vm.$nextTick()
    expect(w.text()).toContain('00:09')
    expect(w.get('.projecao').text()).toBe('6 × 4 = 24 rpm (parcial)')

    const usar = w.findAll('button').find((b) => b.text() === 'Usar valor')!
    await usar.trigger('click')
    const evento = w.emitted('usar')![0][0]
    expect(evento).toEqual({ modo: 'FR', valor: 24, janelaSeg: 15, toques: 6 })
  })

  it('encerra a janela de 15 s e ignora toques depois disso', async () => {
    const w = mount(ContadorBatidas)
    const toque = w.get('button.toque')
    await toque.trigger('click')
    await toque.trigger('click')
    vi.advanceTimersByTime(16_000)
    await w.vm.$nextTick()
    await toque.trigger('click')
    expect(w.get('.numero').text()).toBe('2')
    expect(w.get('.projecao').text()).toBe('2 × 4 = 8 bpm')
    expect(w.emitted('contando')!.at(-1)).toEqual([null])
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
