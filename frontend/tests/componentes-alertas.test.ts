import { afterEach, describe, expect, it } from 'vitest'
import { mount, type VueWrapper } from '@vue/test-utils'
import LinhaAlerta from '@/components/alertas/LinhaAlerta.vue'
import ModalDescartarAlerta from '@/components/alertas/ModalDescartarAlerta.vue'
import { alerta, autor, criarRoteadorDeTeste, MOTIVOS } from './helpers/portal'

let w: VueWrapper | null = null
afterEach(() => {
  w?.unmount()
  w = null
  document.body.innerHTML = ''
})

async function montarLinha(props: Record<string, unknown>) {
  const router = await criarRoteadorDeTeste('/')
  w = mount(LinhaAlerta, { props: props as { alerta: ReturnType<typeof alerta> }, global: { plugins: [router] }, attachTo: document.body })
  return w
}

const botao = (rotulo: string) => w!.findAll('button').find((b) => b.text() === rotulo)

describe('LinhaAlerta', () => {
  it('mostra severidade, animal com link para a ficha, valor, regra e estado (ícone + texto)', async () => {
    await montarLinha({ alerta: alerta() })
    const t = w!.text()
    expect(t).toContain('Atenção')
    expect(t).toContain('Thor')
    expect(t).toContain('temperatura 39,8 °C')
    expect(t).toContain('Regra TEMP-CAN-01 · cães: acima de 39,2 °C')
    expect(t).toContain('Aberto')
    expect(w!.find('a.link-animal').attributes('href')).toBe('/animais/a1')
    expect(w!.find('svg').exists()).toBe(true)
  })

  it('alerta aberto: Reconhecer, Resolver e Descartar… emitem os eventos', async () => {
    await montarLinha({ alerta: alerta() })
    await botao('Reconhecer')!.trigger('click')
    await botao('Descartar…')!.trigger('click')
    const vm = w!
    expect(vm.emitted('reconhecer')).toHaveLength(1)
    expect(vm.emitted('descartar')).toHaveLength(1)
  })

  it('Resolver abre o campo "Como foi resolvido" e emite a observação; vazio emite texto vazio', async () => {
    await montarLinha({ alerta: alerta() })
    expect(w!.find('textarea').exists()).toBe(false)
    await botao('Resolver')!.trigger('click')
    await w!.find('textarea').setValue('  Reaferido: normal  ')
    await botao('Marcar como resolvido')!.trigger('click')
    expect(w!.emitted('resolver')![0]).toEqual(['Reaferido: normal'])
    expect(w!.find('textarea').exists()).toBe(false)
    await botao('Resolver')!.trigger('click')
    await botao('Marcar como resolvido')!.trigger('click')
    expect(w!.emitted('resolver')![1]).toEqual([''])
  })

  it('alerta reconhecido não oferece Reconhecer e mostra quem reconheceu', async () => {
    await montarLinha({ alerta: alerta({ state: 'ACKNOWLEDGED', acknowledged: { by: autor(), at: '2026-09-30T12:00:00Z' } }) })
    expect(botao('Reconhecer')).toBeUndefined()
    expect(botao('Resolver')).toBeDefined()
    expect(w!.text()).toContain('Reconhecido por Dra. Helena Bortolini')
  })

  it('sem permissão (Observador) esconde as ações em vez de desabilitar', async () => {
    await montarLinha({ alerta: alerta(), podeTratar: false })
    expect(w!.findAll('button')).toHaveLength(0)
  })

  it('ação em andamento (ocupado) deixa os botões com aria-disabled e engole o clique', async () => {
    await montarLinha({ alerta: alerta(), ocupado: true })
    expect(botao('Reconhecer')!.attributes('aria-disabled')).toBe('true')
    await botao('Reconhecer')!.trigger('click')
    expect(w!.emitted('reconhecer')).toBeUndefined()
  })

  it('descartados e resolvidos não têm ações e mostram o desfecho com motivo e observação', async () => {
    await montarLinha({
      alerta: alerta({ state: 'DISMISSED', dismissed: { by: autor('Dr. Marcos Lemos'), at: '2026-09-30T12:30:00Z', reason: { code: 'DR-01', label: 'Falso positivo' }, note: 'agitado' } }),
    })
    expect(w!.findAll('button')).toHaveLength(0)
    expect(w!.text()).toContain('Descartado por Dr. Marcos Lemos')
    expect(w!.text()).toContain('Motivo: Falso positivo · agitado')
    w!.unmount()
    await montarLinha({ alerta: alerta({ state: 'RESOLVED', resolved: { by: null, at: '2026-09-30T12:30:00Z', note: null } }) })
    expect(w!.text()).toContain('Resolvido pelo sistema')
  })

  it('alerta de ambiente (sem animal) mostra o endereço e nenhum link', async () => {
    await montarLinha({ alerta: alerta({ animal: null }) })
    expect(w!.find('a.link-animal').exists()).toBe(false)
    expect(w!.text()).toContain('Fazenda Sol')
  })
})

describe('ModalDescartarAlerta', () => {
  const montarModal = (props: Record<string, unknown> = {}) => {
    w = mount(ModalDescartarAlerta, { props: { alerta: alerta(), motivos: MOTIVOS, ...props }, attachTo: document.body })
    return w
  }
  const confirmar = () => [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Descartar alerta') as HTMLButtonElement
  const select = () => document.body.querySelector('select') as HTMLSelectElement
  const area = () => document.body.querySelector('textarea') as HTMLTextAreaElement

  async function escolher(codigo: string) {
    select().value = codigo
    select().dispatchEvent(new Event('change'))
    await w!.vm.$nextTick()
  }

  it('mostra o contexto do alerta, as opções do catálogo e a nota de auditoria', () => {
    montarModal()
    const t = document.body.textContent!
    expect(t).toContain('Thor · temperatura 39,8 °C (regra TEMP-CAN-01)')
    expect(t).toContain('Motivo (obrigatório)')
    expect(t).toContain('O alerta não é apagado: o descarte fica na auditoria com seu nome, motivo e horário.')
    expect([...select().options].map((o) => o.textContent)).toEqual(['Selecione um motivo', 'Erro de aferição', 'Falso positivo: animal agitado na aferição', 'Outro (exige observação)'])
  })

  it('sem motivo, "Descartar alerta" fica desabilitado e não emite nada', async () => {
    montarModal()
    expect(confirmar().getAttribute('aria-disabled')).toBe('true')
    confirmar().click()
    await w!.vm.$nextTick()
    expect(w!.emitted('confirmar')).toBeUndefined()
  })

  it('com motivo emite { reasonCode, note } (observação opcional)', async () => {
    montarModal()
    await escolher('DR-02')
    expect(confirmar().getAttribute('aria-disabled')).toBeNull()
    area().value = '  reaferir em 20 minutos  '
    area().dispatchEvent(new Event('input'))
    await w!.vm.$nextTick()
    confirmar().click()
    await w!.vm.$nextTick()
    expect(w!.emitted('confirmar')![0]).toEqual([{ reasonCode: 'DR-02', note: 'reaferir em 20 minutos' }])
  })

  it('motivo que exige observação (requiresNote) bloqueia até haver texto', async () => {
    montarModal()
    await escolher('DR-99')
    expect(document.body.textContent).toContain('Observação (obrigatório)')
    expect(confirmar().getAttribute('aria-disabled')).toBe('true')
    confirmar().click()
    await w!.vm.$nextTick()
    expect(w!.emitted('confirmar')).toBeUndefined()
    area().value = 'motivo detalhado'
    area().dispatchEvent(new Event('input'))
    await w!.vm.$nextTick()
    confirmar().click()
    await w!.vm.$nextTick()
    expect(w!.emitted('confirmar')![0]).toEqual([{ reasonCode: 'DR-99', note: 'motivo detalhado' }])
  })

  it('salvando trava o formulário e mostra o erro do servidor; Cancelar emite fechar', async () => {
    montarModal({ salvando: true, erro: 'Falha ao descartar.' })
    expect(select().disabled).toBe(true)
    expect(document.body.querySelector('[role="alert"]')!.textContent).toContain('Falha ao descartar.')
    w!.unmount()
    montarModal()
    const cancelar = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Cancelar') as HTMLButtonElement
    cancelar.click()
    await w!.vm.$nextTick()
    expect(w!.emitted('fechar')).toHaveLength(1)
  })
})
