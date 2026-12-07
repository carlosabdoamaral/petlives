import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { limparCatalogoLeve } from '@/services/filtros'
import { LayoutStore } from '@/stores/LayoutStore'
import { PainelStore } from '@/stores/PainelStore'
import PainelView from '@/views/PainelView.vue'
import { alerta, CATALOGO, criarRoteadorDeTeste, entrarComo, pagina, painel, problema, simularApi, type Chamada } from './helpers/portal'

let w: VueWrapper | null = null
beforeEach(() => {
  limparCatalogoLeve()
  PainelStore.recriar()
  LayoutStore.instancia.limpar()
})
afterEach(() => {
  w?.unmount()
  w = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

const porAba: Record<string, ReturnType<typeof alerta>[]> = {
  ACTIVE: [
    alerta({ id: 'a1', severity: 'CRITICAL', animal: { id: 'a2', name: 'Estrela', speciesCode: 'HORSE', speciesName: 'Equino' }, summary: 'FC 72 bpm', ruleCode: 'FC-EQU-02', ruleDescription: 'equinos adultos: acima de 60 bpm em repouso' }),
    alerta({ id: 'a2' }),
    alerta({ id: 'a3', state: 'ACKNOWLEDGED', severity: 'INFO', summary: 'antirrábica vence em 18 dias', ruleCode: 'VAC-AGENDA-01', ruleDescription: 'aviso com 30 dias de antecedência' }),
  ],
  DISMISSED: [alerta({ id: 'd1', state: 'DISMISSED', dismissed: { by: { id: 'u', name: 'Dr. Marcos', profile: 'VET' }, at: '2026-09-29T10:00:00Z', reason: { code: 'DR-02', label: 'Erro de aferição' }, note: null } })],
  RESOLVED: [],
}

function api(extra?: (c: Chamada) => unknown, dash = painel()) {
  return simularApi((c) => {
    if (c.caminho.endsWith('/dashboard/today')) return dash
    if (c.caminho.endsWith('/catalogs')) return CATALOGO
    if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c', name: 'Fazenda Sol', status: 'ACTIVE' }])
    if (c.caminho.endsWith('/alerts')) return pagina(porAba[c.url.searchParams.get('tab') ?? 'ACTIVE'])
    return extra?.(c)
  })
}

async function montar(caminho = '/') {
  const router = await criarRoteadorDeTeste(caminho)
  w = mount(PainelView, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

const botoes = (rotulo: string) => w!.findAll('button').filter((b) => b.text() === rotulo)

describe('PainelView', () => {
  it('mostra título, data e hora da sincronização, cartões de resumo e conflitos (design 2A)', async () => {
    entrarComo('VET')
    api()
    await montar()
    const t = w!.text()
    expect(w!.find('h1').text()).toBe('Hoje')
    expect(t).toContain('Quarta-feira, 30 de setembro · sincronizado às 09:14')
    expect(t).toContain('Animais ativos')
    expect(t).toContain('248')
    expect(t).toContain('131 cães · 54 gatos · 22 equinos') // três maiores, por quantidade
    expect(t).not.toContain('coelhos')
    expect(t).toContain('Atendimentos da semana')
    expect(t).toContain('12 hoje')
    expect(t).toContain('2 críticos · 6 atenção · 4 informativos')
    expect(t).toContain('3 itens em conflito de sincronização exigem revisão')
    const revisar = w!.findAll('a').find((a) => a.text() === 'Revisar')!
    expect(revisar.attributes('href')).toBe('/sincronizacao')
  })

  it('central de alertas: linhas com severidade, regra, estado e ações; rodapé de apoio', async () => {
    entrarComo('VET')
    api()
    await montar()
    const t = w!.text()
    expect(t).toContain('Central de alertas')
    expect(t).toContain('Crítico')
    expect(t).toContain('Estrela')
    expect(t).toContain('Regra FC-EQU-02 · equinos adultos: acima de 60 bpm em repouso')
    expect(botoes('Reconhecer')).toHaveLength(2) // o reconhecido não oferece Reconhecer
    expect(botoes('Descartar…')).toHaveLength(3)
    expect(t).toContain('Alertas são sinalizações de apoio; a conduta é do veterinário. Descartar exige motivo e fica na auditoria.')
  })

  it('cartões inferiores: agenda sanitária com status em texto, partos e plano alimentar', async () => {
    entrarComo('VET')
    api()
    await montar()
    const t = w!.text()
    expect(t).toContain('Atrasada 18 d')
    expect(t).toContain('Atrasada 10 d')
    expect(t).toContain('em 18 dias')
    expect(t).toContain('Influenza equina · Reforço')
    expect(t).toContain('Coelha · dia 24 de 31')
    expect(t).toContain('07/10')
    expect(t).toContain('86%')
    expect(t).toContain('aderência nos últimos 7 dias')
    expect(t).toContain('6 execuções pendentes hoje')
    expect(t).toContain('Ração terapêutica · 12:00')
    expect(t).toContain('pendente')
    expect(t).toContain('atrasada 2 h 10 min')
    expect(w!.findAll('a').filter((a) => a.text() === 'Ver agenda').map((a) => a.attributes('href'))).toEqual(['/agenda?aba=sanitaria', '/agenda?aba=reprodutiva', '/agenda?aba=alimentar'])
  })

  it('abas filtram: Descartados e Resolvidos pedem outro tab à API e mostram o estado vazio', async () => {
    entrarComo('VET')
    const { chamadas } = api()
    await montar()
    const aba = (rotulo: string) => w!.findAll('[role="tab"]').find((b) => b.text() === rotulo)!
    expect(aba('Em andamento').attributes('aria-selected')).toBe('true')

    await aba('Descartados').trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Descartado por Dr. Marcos')
    expect(w!.text()).toContain('Motivo: Erro de aferição')
    expect(botoes('Reconhecer')).toHaveLength(0) // sem ações nos descartados

    await aba('Resolvidos').trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Nenhum alerta resolvido.')
    const tabs = chamadas.filter((c) => c.caminho.endsWith('/alerts')).map((c) => c.url.searchParams.get('tab'))
    expect(tabs).toEqual(['ACTIVE', 'DISMISSED', 'RESOLVED'])
  })

  it('filtros Local e Espécie vão para a URL e para as duas consultas', async () => {
    entrarComo('VET')
    const { chamadas } = api()
    const router = await montar()
    const local = w!.findAll('select')[0]
    await local.setValue('e1')
    await flushPromises()
    expect(router.currentRoute.value.query.local).toBe('e1')
    const dash = chamadas.filter((c) => c.caminho.endsWith('/dashboard/today')).at(-1)!
    const lista = chamadas.filter((c) => c.caminho.endsWith('/alerts')).at(-1)!
    expect(dash.url.searchParams.get('addressId')).toBe('e1')
    expect(lista.url.searchParams.get('addressId')).toBe('e1')

    await w!.findAll('select')[1].setValue('s1')
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({ local: 'e1', especie: 's1' })
    expect(chamadas.filter((c) => c.caminho.endsWith('/alerts')).at(-1)!.url.searchParams.get('speciesId')).toBe('s1')
  })

  it('lê os filtros da URL ao abrir', async () => {
    entrarComo('VET')
    const { chamadas } = api()
    await montar('/?local=e1&especie=s2')
    const lista = chamadas.find((c) => c.caminho.endsWith('/alerts'))!
    expect(lista.url.searchParams.get('addressId')).toBe('e1')
    expect(lista.url.searchParams.get('speciesId')).toBe('s2')
  })

  it('Reconhecer: a linha vira "Reconhecido" e aparece o aviso, sem "Desfazer"', async () => {
    entrarComo('VET')
    api((c) => (c.caminho.endsWith('/acknowledge') ? alerta({ id: 'a1', state: 'ACKNOWLEDGED', version: 2 }) : undefined))
    await montar()
    await botoes('Reconhecer')[0].trigger('click')
    await flushPromises()
    expect(botoes('Reconhecer')).toHaveLength(1)
    expect(LayoutStore.instancia.estado.avisos.map((a) => a.texto)).toEqual(['Alerta reconhecido.'])
    expect(LayoutStore.instancia.estado.avisos[0].aoAcionar).toBeNull()
  })

  it('Resolver com observação chama L5 e tira o alerta da aba Em andamento', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api((c) => (c.caminho.endsWith('/resolve') ? alerta({ id: 'a1', state: 'RESOLVED' }) : undefined))
    await montar()
    await botoes('Resolver')[0].trigger('click')
    await w!.find('textarea').setValue('Reaferido, normal')
    await botoes('Marcar como resolvido')[0].trigger('click')
    await flushPromises()
    const chamada = chamadas.find((c) => c.caminho.endsWith('/alerts/a1/resolve'))!
    expect(chamada.corpo).toEqual({ note: 'Reaferido, normal', baseVersion: 1 })
    expect(w!.findAll('li[data-alerta-id]').map((l) => l.attributes('data-alerta-id'))).toEqual(['a2', 'a3'])
    expect(LayoutStore.instancia.estado.avisos.some((a) => a.texto === 'Alerta resolvido.')).toBe(true)
  })

  it('Descartar abre o modal; o motivo é obrigatório e a confirmação chama L6 com motivo e observação', async () => {
    entrarComo('VET')
    const { chamadas } = api((c) => (c.caminho.endsWith('/dismiss') ? alerta({ id: 'a2', state: 'DISMISSED' }) : undefined))
    await montar()
    await botoes('Descartar…')[1].trigger('click') // alerta a2 (Thor)
    await flushPromises()
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    expect(document.body.textContent).toContain('Thor · temperatura 39,8 °C (regra TEMP-CAN-01)')
    const confirmar = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Descartar alerta') as HTMLButtonElement
    expect(confirmar.getAttribute('aria-disabled')).toBe('true')
    confirmar.click()
    await flushPromises()
    expect(chamadas.some((c) => c.caminho.endsWith('/dismiss'))).toBe(false)

    const select = document.body.querySelector('[role="dialog"] select') as HTMLSelectElement
    select.value = 'DR-01'
    select.dispatchEvent(new Event('change'))
    const area = document.body.querySelector('[role="dialog"] textarea') as HTMLTextAreaElement
    area.value = 'Animal ofegante após deslocamento'
    area.dispatchEvent(new Event('input'))
    await flushPromises()
    confirmar.click()
    await flushPromises()
    const d = chamadas.find((c) => c.caminho.endsWith('/alerts/a2/dismiss'))!
    expect(d.corpo).toEqual({ reasonCode: 'DR-01', note: 'Animal ofegante após deslocamento', baseVersion: 1 })
    expect(document.body.querySelector('[role="dialog"]')).toBeNull()
    expect(w!.findAll('li[data-alerta-id]').map((l) => l.attributes('data-alerta-id'))).toEqual(['a1', 'a3'])
    expect(LayoutStore.instancia.estado.avisos.some((a) => a.texto === 'Alerta descartado.')).toBe(true)
  })

  it('erro ao descartar mantém o modal aberto com a mensagem e devolve a linha', async () => {
    entrarComo('VET')
    api((c) => (c.caminho.endsWith('/dismiss') ? problema(500, 'internal-error') : undefined))
    await montar()
    await botoes('Descartar…')[0].trigger('click')
    await flushPromises()
    const select = document.body.querySelector('[role="dialog"] select') as HTMLSelectElement
    select.value = 'DR-02'
    select.dispatchEvent(new Event('change'))
    await flushPromises()
    ;([...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Descartar alerta') as HTMLButtonElement).click()
    await flushPromises()
    expect(document.body.querySelector('[role="dialog"]')).not.toBeNull()
    expect(document.body.querySelector('[role="alert"]')!.textContent).toContain('Detalhe internal-error')
    expect(w!.findAll('li[data-alerta-id]')).toHaveLength(3)
  })

  it('Observador vê o painel sem coluna de ações e sem faixa de conflitos', async () => {
    entrarComo('OBSERVER')
    api(undefined, painel({ syncConflicts: { open: 0 } }))
    await montar()
    expect(w!.findAll('li[data-alerta-id]')).toHaveLength(3)
    expect(botoes('Reconhecer')).toHaveLength(0)
    expect(botoes('Descartar…')).toHaveLength(0)
    expect(w!.text()).not.toContain('conflito de sincronização')
  })

  it('sem alertas mostra "Nenhum alerta em andamento." e listas vazias da agenda', async () => {
    entrarComo('VET')
    porAba.ACTIVE.splice(0, 3)
    api(undefined, painel({ sanitaryAgenda: [], expectedBirths: [], feeding: { adherence7dPercent: null, pendingTodayCount: 0, pendingToday: [] } }))
    await montar()
    const t = w!.text()
    expect(t).toContain('Nenhum alerta em andamento.')
    expect(t).toContain('Nenhuma vacina atrasada ou a vencer em 30 dias.')
    expect(t).toContain('Nenhum parto previsto nos próximos 60 dias.')
    expect(t).toContain('Nenhuma execução pendente hoje')
  })

  it('erro no resumo mostra "Tentar de novo" e a central de alertas continua visível', async () => {
    entrarComo('VET')
    let falhar = true
    simularApi((c) => {
      if (c.caminho.endsWith('/dashboard/today')) return falhar ? problema(500, 'internal-error') : painel()
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([])
      if (c.caminho.endsWith('/alerts')) return pagina([alerta()])
    })
    await montar()
    expect(w!.text()).toContain('Detalhe internal-error')
    expect(w!.text()).toContain('Central de alertas')
    falhar = false
    await botoes('Tentar de novo')[0].trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('248')
  })
})
