import { afterEach, describe, expect, it } from 'vitest'
import { h } from 'vue'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import SeloEstadoAlerta from '@/components/ui/SeloEstadoAlerta.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import Contador from '@/components/ui/Contador.vue'
import IndicadorSincronizacao from '@/components/ui/IndicadorSincronizacao.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import Abas from '@/components/ui/Abas.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import { ICONES } from '@/data/icones'

let aberto: VueWrapper | null = null
afterEach(() => {
  aberto?.unmount()
  aberto = null
  document.body.innerHTML = ''
})

describe('BotaoPl', () => {
  it('renderiza rótulo, variante e tamanho, e emite click', async () => {
    const w = mount(BotaoPl, { props: { variante: 'tonal', tamanho: 40 }, slots: { default: 'Reconhecer' } })
    expect(w.text()).toBe('Reconhecer')
    expect(w.classes()).toEqual(expect.arrayContaining(['v-tonal', 't-40']))
    await w.trigger('click')
    expect(w.emitted('click')).toHaveLength(1)
  })

  it('desabilitado usa aria-disabled, continua focável e engole o clique', async () => {
    const w = mount(BotaoPl, { props: { desabilitado: true }, slots: { default: 'Salvar' } })
    expect(w.attributes('aria-disabled')).toBe('true')
    expect(w.attributes('disabled')).toBeUndefined()
    await w.trigger('click')
    expect(w.emitted('click')).toBeUndefined()
  })

  it('carregando mostra o spinner e ignora o clique', async () => {
    const w = mount(BotaoPl, { props: { carregando: true }, slots: { default: 'Entrando…' } })
    expect(w.attributes('aria-busy')).toBe('true')
    await w.trigger('click')
    expect(w.emitted('click')).toBeUndefined()
  })
})

describe('Icone', () => {
  it('é decorativo e renderiza o miolo do ícone', () => {
    const w = mount(Icone, { props: { nome: 'check-circle' } })
    expect(w.attributes('aria-hidden')).toBe('true')
    expect(w.find('circle').exists()).toBe(true)
  })
  it('traz os ícones usados nos desenhos', () => {
    for (const n of ['paw', 'stethoscope', 'calendar', 'sync', 'grid', 'alert-triangle', 'alert-circle', 'info', 'eye', 'x', 'check-circle', 'lock', 'history', 'cloud-off', 'plus', 'chevron-down', 'search', 'user', 'building', 'map-pin', 'file', 'shield', 'list', 'settings', 'logout', 'menu']) {
      expect(ICONES).toHaveProperty(n)
    }
  })
})

describe('selos (ícone + texto, nunca só cor)', () => {
  it('severidade', () => {
    const w = mount(SeloSeveridade, { props: { severidade: 'CRITICAL' } })
    expect(w.text()).toBe('Crítico')
    expect(w.find('svg').exists()).toBe(true)
    expect(mount(SeloSeveridade, { props: { severidade: 'WARNING' } }).text()).toBe('Atenção')
    expect(mount(SeloSeveridade, { props: { severidade: 'INFO' } }).text()).toBe('Informativo')
  })
  it('estado do alerta', () => {
    for (const [estado, texto] of [['OPEN', 'Aberto'], ['ACKNOWLEDGED', 'Reconhecido'], ['DISMISSED', 'Descartado'], ['RESOLVED', 'Resolvido']] as const) {
      const w = mount(SeloEstadoAlerta, { props: { estado } })
      expect(w.text()).toBe(texto)
      expect(w.find('svg').exists()).toBe(true)
    }
  })
})

describe('ControleSegmentado', () => {
  const opcoes = [{ valor: 'normal', rotulo: 'Normal' }, { valor: 'leve', rotulo: 'Leve' }, { valor: 'moderada', rotulo: 'Moderada' }]
  it('radiogroup com setas movendo a seleção', async () => {
    const w = mount(ControleSegmentado, { props: { opcoes, modelValue: 'normal', rotulo: 'Hidratação' }, attachTo: document.body })
    aberto = w
    expect(w.attributes('role')).toBe('radiogroup')
    const radios = w.findAll('[role="radio"]')
    expect(radios.map((r) => r.attributes('aria-checked'))).toEqual(['true', 'false', 'false'])
    await radios[0].trigger('keydown', { key: 'ArrowRight' })
    expect(w.emitted('update:modelValue')?.[0]).toEqual(['leve'])
  })
  it('modo abas usa tablist/tab', () => {
    const w = mount(ControleSegmentado, { props: { opcoes, modelValue: 'leve', rotulo: 'Filtro', modo: 'abas' } })
    expect(w.attributes('role')).toBe('tablist')
    expect(w.findAll('[role="tab"]')[1].attributes('aria-selected')).toBe('true')
  })
})

describe('Contador', () => {
  it('aumenta e diminui dentro dos limites e anuncia o valor', async () => {
    const w = mount(Contador, { props: { modelValue: 5, rotulo: 'Condição corporal', apoio: 'Ideal: 4 a 5 de 9' } })
    expect(w.find('[aria-live="polite"]').text()).toBe('5')
    await w.find('[aria-label="Aumentar condição corporal"]').trigger('click')
    expect(w.emitted('update:modelValue')?.[0]).toEqual([6])
    await w.find('[aria-label="Diminuir condição corporal"]').trigger('click')
    expect(w.emitted('update:modelValue')?.[1]).toEqual([4])
    const noLimite = mount(Contador, { props: { modelValue: 9, rotulo: 'Condição corporal' } })
    await noLimite.find('[aria-label="Aumentar condição corporal"]').trigger('click')
    expect(noLimite.emitted('update:modelValue')).toBeUndefined()
  })
})

describe('IndicadorSincronizacao', () => {
  it('textos dos 4 estados', () => {
    expect(mount(IndicadorSincronizacao, { props: { estado: 'offline', quantidade: 3 } }).text()).toContain('Offline · 3 registros pendentes de envio')
    expect(mount(IndicadorSincronizacao, { props: { estado: 'sincronizando', quantidade: 3, atual: 2 } }).text()).toContain('Sincronizando 2 de 3 registros')
    expect(mount(IndicadorSincronizacao, { props: { estado: 'sincronizado' } }).text()).toContain('Tudo sincronizado')
    expect(mount(IndicadorSincronizacao, { props: { estado: 'conflito', quantidade: 1 } }).text()).toContain('1 registro em conflito precisa de revisão')
  })
})

describe('CampoTexto', () => {
  it('liga rótulo, erro e aria-describedby; mostra (obrigatório)', () => {
    const w = mount(CampoTexto, { props: { rotulo: 'E-mail', obrigatorio: true, erro: 'Informe seu e-mail.', modelValue: '' } })
    const input = w.find('input')
    expect(w.find('label').attributes('for')).toBe(input.attributes('id'))
    expect(w.text()).toContain('(obrigatório)')
    expect(input.attributes('aria-invalid')).toBe('true')
    const idErro = input.attributes('aria-describedby') as string
    expect(w.find(`#${idErro}`).text()).toContain('Informe seu e-mail.')
  })
  it('emite update:modelValue e alterna a senha', async () => {
    const w = mount(CampoTexto, { props: { rotulo: 'Senha', tipo: 'password', revelavel: true, modelValue: '' } })
    await w.find('input').setValue('abc')
    expect(w.emitted('update:modelValue')?.[0]).toEqual(['abc'])
    expect(w.find('input').attributes('type')).toBe('password')
    await w.find('button').trigger('click')
    expect(w.find('input').attributes('type')).toBe('text')
  })
})

describe('ModalDialogo', () => {
  function montar() {
    const w = mount({ components: { ModalDialogo, BotaoPl }, render() { return h(ModalDialogo, { titulo: 'Descartar alerta', contexto: 'Thor · temperatura 39,8 °C' }, { default: () => h('p', 'Corpo'), rodape: () => [h('button', { id: 'a' }, 'Cancelar'), h('button', { id: 'b' }, 'Descartar alerta')] }) } }, { attachTo: document.body })
    aberto = w
    return w
  }
  it('tem role dialog, aria-modal e título ligado por aria-labelledby', () => {
    montar()
    const d = document.body.querySelector('[role="dialog"]') as HTMLElement
    expect(d).not.toBeNull()
    expect(d.getAttribute('aria-modal')).toBe('true')
    expect(document.getElementById(d.getAttribute('aria-labelledby') as string)?.textContent).toBe('Descartar alerta')
    expect(document.getElementById(d.getAttribute('aria-describedby') as string)?.textContent).toContain('39,8')
  })
  it('foca o primeiro controle, prende o Tab e fecha com Esc', async () => {
    const fechou: number[] = []
    const w = mount({ components: { ModalDialogo }, render() { return h(ModalDialogo, { titulo: 'T', onFechar: () => fechou.push(1) }, { rodape: () => [h('button', { id: 'a' }, 'A'), h('button', { id: 'b' }, 'B')] }) } }, { attachTo: document.body })
    aberto = w
    await flushPromises()
    const a = document.getElementById('a') as HTMLElement
    const b = document.getElementById('b') as HTMLElement
    expect(document.activeElement).toBe(a)
    b.focus()
    const tab = new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true })
    b.dispatchEvent(tab)
    expect(tab.defaultPrevented).toBe(true)
    expect(document.activeElement).toBe(a)
    const shift = new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true })
    a.dispatchEvent(shift)
    expect(document.activeElement).toBe(b)
    b.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    expect(fechou).toHaveLength(1)
  })
})

describe('Abas', () => {
  it('tablist/tab/tabpanel ligados e navegação por setas', async () => {
    const abas = [{ chave: 'historico', rotulo: 'Histórico' }, { chave: 'vacinas', rotulo: 'Vacinas' }]
    const w = mount(Abas, { props: { abas, modelValue: 'historico', rotulo: 'Seções da ficha' }, slots: { default: 'Conteúdo' }, attachTo: document.body })
    aberto = w
    const tabs = w.findAll('[role="tab"]')
    expect(tabs[0].attributes('aria-selected')).toBe('true')
    const painel = w.find('[role="tabpanel"]')
    expect(tabs[0].attributes('aria-controls')).toBe(painel.attributes('id'))
    expect(painel.attributes('aria-labelledby')).toBe(tabs[0].attributes('id'))
    await tabs[0].trigger('keydown', { key: 'ArrowRight' })
    expect(w.emitted('update:modelValue')?.[0]).toEqual(['vacinas'])
  })
})

describe('ListaCarregarMais', () => {
  it('mostra "Carregar anteriores (N)" e emite carregar; some sem mais páginas', async () => {
    const w = mount(ListaCarregarMais, { props: { temMais: true, restantes: 43, rotulo: 'Carregar anteriores', contagem: true } })
    expect(w.text()).toBe('Carregar anteriores (43)')
    await w.find('button').trigger('click')
    expect(w.emitted('carregar')).toHaveLength(1)
    expect(mount(ListaCarregarMais, { props: { temMais: false } }).find('button').exists()).toBe(false)
  })
})

describe('TabelaCrud', () => {
  const colunas = [{ chave: 'name', rotulo: 'Nome', titulo: true }, { chave: 'species.name', rotulo: 'Espécie' }]
  const linhas = [{ id: '1', name: 'Golden retriever', species: { name: 'Cão' }, active: true }, { id: '2', name: 'Siamês', species: { name: 'Gato' }, active: false }]

  it('renderiza colunas com th scope, valor aninhado, e ações Editar / menu', async () => {
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças' } })
    expect(w.findAll('th[scope="col"]').length).toBeGreaterThanOrEqual(2)
    expect(w.text()).toContain('Cão')
    await w.find('table button').trigger('click') // "Editar" da 1ª linha
    expect(w.emitted('editar')?.[0][0]).toMatchObject({ id: '1' })
    await w.find('button[aria-haspopup="true"]').trigger('click')
    expect(w.text()).toContain('Inativar')
  })

  it('busca com debounce de 300 ms e estados vazio/erro', async () => {
    const { vi } = await import('vitest')
    vi.useFakeTimers()
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças' } })
    await w.find('input[type="search"]').setValue('gold')
    vi.advanceTimersByTime(299)
    expect(w.emitted('buscar')).toBeUndefined()
    vi.advanceTimersByTime(2)
    expect(w.emitted('buscar')?.[0]).toEqual(['gold'])
    vi.useRealTimers()
    expect(mount(TabelaCrud, { props: { colunas, linhas: [], rotuloTabela: 'Raças', textoVazio: 'Nenhuma raça.' } }).text()).toContain('Nenhuma raça.')
    const comErro = mount(TabelaCrud, { props: { colunas, linhas: [], rotuloTabela: 'Raças', erro: 'Falhou' } })
    await comErro.find('button').trigger('click')
    expect(comErro.text()).toContain('Falhou')
    expect(comErro.emitted('repetir')).toHaveLength(1)
  })

  it('somente leitura esconde Editar e Inativar', () => {
    const w = mount(TabelaCrud, { props: { colunas, linhas, rotuloTabela: 'Raças', somenteLeitura: true } })
    expect(w.text()).not.toContain('Editar')
  })
})

describe('FormularioCrud', () => {
  const secoes = [{ titulo: 'Dados', campos: [
    { chave: 'name', rotulo: 'Nome', tipo: 'texto' as const, obrigatorio: true },
    { chave: 'weight', rotulo: 'Peso adulto (kg)', tipo: 'numero' as const },
    { chave: 'active', rotulo: 'Ativo', tipo: 'sim-nao' as const },
  ] }]

  it('emite uma cópia do modelo ao digitar (vírgula vira número) e mostra o resumo de erros com link', async () => {
    const w = mount(FormularioCrud, {
      props: { modelValue: { name: '', weight: null, active: null }, secoes, modo: 'pagina', titulo: 'Raça', erros: [{ field: 'name', code: 'REQUIRED', message: 'Informe o nome.' }] },
      attachTo: document.body,
    })
    aberto = w
    expect(w.text()).toContain('Corrija 1 campo para salvar.')
    expect(w.text()).toContain('Informe o nome.')
    const campos = w.findAll('input')
    await campos[1].setValue('32,5')
    expect(w.emitted('update:modelValue')?.[0][0]).toEqual({ name: '', weight: 32.5, active: null })
    await w.findAll('[role="radio"]')[0].trigger('click')
    expect((w.emitted('update:modelValue')?.[1][0] as Record<string, unknown>).active).toBe(true)
  })

  it('cancelar com alterações pede confirmação; sem alterações cancela direto', async () => {
    const w = mount(FormularioCrud, { props: { modelValue: { name: 'A' }, secoes: [{ campos: [{ chave: 'name', rotulo: 'Nome', tipo: 'texto' as const }] }], modo: 'pagina' }, attachTo: document.body })
    aberto = w
    const cancelar = () => w.findAll('button').find((b) => b.text() === 'Cancelar')!
    await cancelar().trigger('click')
    expect(w.emitted('cancelar')).toHaveLength(1)
    await w.setProps({ modelValue: { name: 'B' } })
    await cancelar().trigger('click')
    expect(w.emitted('cancelar')).toHaveLength(1)
    expect(document.body.textContent).toContain('Descartar alterações?')
  })
})
