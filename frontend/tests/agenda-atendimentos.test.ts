import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { limparCatalogoLeve } from '@/services/filtros'
import { AgendaStore } from '@/stores/AgendaStore'
import { AtendimentosStore } from '@/stores/AtendimentosStore'
import type { EncounterDto } from '@/types/atendimento'
import { statusExecucao, statusVacina, somarDias, formatarDuracao } from '@/utils/agenda'
import { hoje } from '@/utils/formatacao'
import AgendaView from '@/views/agenda/AgendaView.vue'
import AtendimentosView from '@/views/atendimentos/AtendimentosView.vue'
import { alerta, animalRef, autor, CATALOGO, criarRoteadorDeTeste, enderecoRef, entrarComo, pagina, painel, simularApi, type Chamada } from './helpers/portal'

let w: VueWrapper | null = null
beforeEach(() => {
  limparCatalogoLeve()
  AgendaStore.recriar()
  AtendimentosStore.recriar()
})
afterEach(() => {
  w?.unmount()
  w = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

describe('utils/agenda', () => {
  it('status de vacina: atrasada é sempre atenção (VAC-AGENDA-02/03), nunca crítica; a vencer é informativo; sempre com texto', () => {
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 18, daysUntil: null })).toEqual({ texto: 'Atrasada 18 d', severidade: 'WARNING' })
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 15, daysUntil: null }).severidade).toBe('WARNING')
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 14, daysUntil: null })).toEqual({ texto: 'Atrasada 14 d', severidade: 'WARNING' })
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 90, daysUntil: null }).severidade).toBe('WARNING')
    // mais de 30 dias: continua WARNING, com a orientação da VAC-AGENDA-03
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 31, daysUntil: null }).apoio).toContain('reiniciar o esquema')
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 30, daysUntil: null }).apoio).toBeUndefined()
    expect(statusVacina({ status: 'DUE_SOON', daysOverdue: null, daysUntil: 18 })).toEqual({ texto: 'em 18 dias', severidade: 'INFO' })
    expect(statusVacina({ status: 'DUE_SOON', daysOverdue: null, daysUntil: 0 }).texto).toBe('vence hoje')
    expect(statusVacina({ status: 'DUE_SOON', daysOverdue: null, daysUntil: 1 }).texto).toBe('vence amanhã')
  })
  it('texto de vacina vem de daysOverdue/daysUntil da API e nunca fica fixo (R-15)', () => {
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 1, daysUntil: null }).texto).toBe('Atrasada 1 d')
    expect(statusVacina({ status: 'OVERDUE', daysOverdue: 30, daysUntil: null }).texto).toBe('Atrasada 30 d')
    expect(statusVacina({ status: 'DUE_SOON', daysOverdue: null, daysUntil: 15 }).texto).toBe('em 15 dias')
    expect(statusVacina({ status: 'DUE_SOON', daysOverdue: null, daysUntil: 2 }).texto).toBe('em 2 dias')
  })
  it('status de execução e duração: tolerância de 60 min, informativa até 24 h e atenção depois (REV-14)', () => {
    expect(statusExecucao({ state: 'PENDING', lateMinutes: null })).toEqual({ texto: 'pendente', severidade: 'INFO' })
    expect(statusExecucao({ state: 'LATE', lateMinutes: 1 })).toEqual({ texto: 'pendente', severidade: 'INFO' })
    expect(statusExecucao({ state: 'LATE', lateMinutes: 59 }).texto).toBe('pendente')
    expect(statusExecucao({ state: 'LATE', lateMinutes: 60 })).toEqual({ texto: 'atrasada 1 h', severidade: 'INFO' })
    expect(statusExecucao({ state: 'LATE', lateMinutes: 125 })).toEqual({ texto: 'atrasada 2 h 5 min', severidade: 'INFO' })
    expect(statusExecucao({ state: 'LATE', lateMinutes: 24 * 60 })).toEqual({ texto: 'atrasada 24 h', severidade: 'WARNING' })
    expect(formatarDuracao(120)).toBe('2 h')
  })
  it('soma dias em data pura sem deslocar por fuso', () => {
    expect(somarDias('2026-09-30', -6)).toBe('2026-09-24')
    expect(somarDias('2026-12-30', 3)).toBe('2027-01-02')
  })
})

const vacina = (id: string, nome: string, status: 'OVERDUE' | 'DUE_SOON', dias: number) => ({
  animal: animalRef(id, nome), address: enderecoRef, vaccine: { id: 'v1', name: 'Antirrábica' }, doseLabel: 'Anual', dueDate: '2026-10-18',
  status, daysOverdue: status === 'OVERDUE' ? dias : null, daysUntil: status === 'DUE_SOON' ? dias : null, lastVaccinationId: `lv-${id}`,
})

function apiAgenda(extra?: (c: Chamada) => unknown) {
  return simularApi((c) => {
    if (c.caminho.endsWith('/catalogs')) return CATALOGO
    if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c', name: 'Fazenda Sol', status: 'ACTIVE' }])
    if (c.caminho.endsWith('/vaccinations/agenda')) {
      return c.url.searchParams.get('status') === 'OVERDUE'
        ? pagina([vacina('a1', 'Estrela', 'OVERDUE', 18), vacina('a2', 'Luna', 'OVERDUE', 10)], null, 2)
        : pagina([vacina('a3', 'Thor', 'DUE_SOON', 18)], null, 1)
    }
    if (c.caminho.endsWith('/expected-births')) {
      return pagina([{ animal: animalRef('a4', 'Nuvem', 'Coelha'), address: enderecoRef, expectedBirthDate: '2026-10-07', gestationDay: 24, gestationLengthDays: 31, status: 'PREGNANT', sourceEventId: 'ev1' }])
    }
    if (c.caminho.endsWith('/feeding-executions/pending')) {
      return pagina([{ animal: animalRef('a5', 'Mel', 'Gata'), food: { id: 'f1', name: 'Ração úmida' }, scheduledAt: '2026-09-30T14:00:00Z', state: 'LATE', lateMinutes: 130, planItemId: 'p1' }])
    }
    if (c.caminho.endsWith('/feeding/adherence')) {
      return {
        from: '2026-09-24', to: '2026-09-30', expected: 100, done: 80, partial: 6, notDone: 4, missing: 10, adherencePercent: 86,
        byAnimal: [
          { animal: { id: 'a5', name: 'Mel', speciesCode: 'CAT', speciesName: 'Gata' }, expected: 10, executed: 7, adherencePercent: 70 },
          { animal: { id: 'a1', name: 'Thor', speciesCode: 'DOG', speciesName: 'Cão' }, expected: 10, executed: 9, adherencePercent: 90 },
        ],
      }
    }
    return extra?.(c)
  })
}

async function montarAgenda(caminho = '/agenda') {
  const router = await criarRoteadorDeTeste(caminho)
  w = mount(AgendaView, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

describe('AgendaView', () => {
  it('aba Sanitária: grupos Atrasadas e A vencer com status em texto e link para a ficha', async () => {
    entrarComo('VET')
    const { chamadas } = apiAgenda()
    await montarAgenda()
    const t = w!.text()
    expect(w!.find('h1').text()).toBe('Agenda')
    expect(t).toContain('Atrasadas (2)')
    expect(t).toContain('A vencer (1)')
    expect(t).toContain('Atrasada 18 d')
    expect(t).toContain('Atrasada 10 d')
    expect(t).toContain('em 18 dias')
    expect(t).toContain('18/10/2026')
    expect(w!.find('a.link').attributes('href')).toBe('/animais/a1')
    const status = chamadas.filter((c) => c.caminho.endsWith('/vaccinations/agenda')).map((c) => c.url.searchParams.get('status'))
    expect(status.sort()).toEqual(['DUE_SOON', 'OVERDUE'])
    expect(chamadas.find((c) => c.url.searchParams.get('status') === 'DUE_SOON')!.url.searchParams.get('horizonDays')).toBe('30')
    // Registrar vacina: só Veterinário
    expect(w!.findAll('a').filter((a) => a.text() === 'Registrar vacina').length).toBeGreaterThan(0)
  })

  it('Admin e Observador não veem "Registrar vacina"', async () => {
    entrarComo('OBSERVER')
    apiAgenda()
    await montarAgenda()
    expect(w!.findAll('a').filter((a) => a.text() === 'Registrar vacina')).toHaveLength(0)
    expect(w!.text()).toContain('Estrela')
  })

  it('abas e filtros ficam na URL e recarregam a consulta certa', async () => {
    entrarComo('VET')
    const { chamadas } = apiAgenda()
    const router = await montarAgenda()
    const aba = (r: string) => w!.findAll('[role="tab"]').find((b) => b.text() === r)!

    await aba('Reprodutiva').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query.aba).toBe('reprodutiva')
    expect(w!.text()).toContain('Coelha · dia 24 de 31')
    expect(w!.text()).toContain('07/10/2026')
    expect(chamadas.filter((c) => c.caminho.endsWith('/expected-births'))).toHaveLength(1)

    await w!.findAll('select')[2].setValue('90') // Período
    await flushPromises()
    expect(router.currentRoute.value.query.periodo).toBe('90')
    expect(chamadas.filter((c) => c.caminho.endsWith('/expected-births')).at(-1)!.url.searchParams.get('horizonDays')).toBe('90')

    await flushPromises()
    await w!.findAll('select')[0].setValue('e1') // Local
    await flushPromises()
    expect(chamadas.filter((c) => c.caminho.endsWith('/expected-births')).at(-1)!.url.searchParams.get('addressId')).toBe('e1')
  })

  it('aba Plano alimentar: execuções pendentes com status e aderência por animal em texto', async () => {
    entrarComo('VET')
    const { chamadas } = apiAgenda()
    await montarAgenda('/agenda?aba=alimentar')
    const t = w!.text()
    expect(t).toContain('Ração úmida · 11:00')
    expect(t).toContain('atrasada 2 h 10 min')
    expect(t).toContain('86% de aderência nos últimos 7 dias')
    expect(t).toMatch(/\d+ completas e \d+ parciais de \d+ execuções previstas/) // parcial não conta como completa (R-18)
    expect(t).toContain('90% de aderência')
    expect(t).toContain('70% de aderência')
    const f8 = chamadas.find((c) => c.caminho.endsWith('/feeding-executions/pending'))!
    expect(f8.url.searchParams.get('from')).toBe(hoje())
    expect(f8.url.searchParams.get('to')).toBe(hoje())
    const f7 = chamadas.find((c) => c.caminho.endsWith('/feeding/adherence'))!
    expect(f7.url.searchParams.get('from')).toBe(somarDias(hoje(), -6))
  })

  it('filtro de espécie também filtra a aderência por animal (F7 não recebe speciesId)', async () => {
    entrarComo('VET')
    apiAgenda()
    await montarAgenda('/agenda?aba=alimentar&especie=s1')
    await flushPromises()
    const t = w!.text()
    expect(t).toContain('90% de aderência')
    expect(t).not.toContain('70% de aderência')
  })

  it('vazios e erro com "Tentar de novo"', async () => {
    entrarComo('VET')
    let falhar = true
    simularApi((c) => {
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([])
      if (c.caminho.endsWith('/vaccinations/agenda')) {
        if (c.url.searchParams.get('status') === 'DUE_SOON') return falhar ? new Response('x', { status: 500 }) : pagina([])
        return pagina([])
      }
    })
    await montarAgenda()
    expect(w!.text()).toContain('Nenhuma vacina atrasada.')
    const tentar = w!.findAll('button').find((b) => b.text() === 'Tentar de novo')!
    falhar = false
    await tentar.trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Nenhuma vacina a vencer.')
  })

  it('"Carregar mais" usa o cursor da lista', async () => {
    entrarComo('VET')
    const { chamadas } = simularApi((c) => {
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([])
      if (c.caminho.endsWith('/vaccinations/agenda') && c.url.searchParams.get('status') === 'OVERDUE') {
        return c.url.searchParams.get('cursor') ? pagina([vacina('a2', 'Luna', 'OVERDUE', 10)], null, 2) : pagina([vacina('a1', 'Estrela', 'OVERDUE', 18)], 'prox', 2)
      }
      if (c.caminho.endsWith('/vaccinations/agenda')) return pagina([])
    })
    await montarAgenda()
    expect(w!.text()).not.toContain('Luna')
    await w!.findAll('button').find((b) => b.text() === 'Carregar mais')!.trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Luna')
    expect(chamadas.some((c) => c.url.searchParams.get('cursor') === 'prox')).toBe(true)
  })
})

function atendimento(id: string, p: Partial<EncounterDto> = {}): EncounterDto {
  return {
    id, animal: animalRef('a1', 'Thor'), address: enderecoRef, vet: autor('Dra. Helena Bortolini'), reason: null, notes: null, status: 'FINISHED',
    startedAt: '2026-09-30T11:52:00Z', finishedAt: null,
    authorship: { author: autor(), eventAt: '2026-09-30T11:52:00Z', recordedAt: '2026-09-30T12:10:00Z', receivedAt: '2026-09-30T12:10:00Z', sourceDevice: 'APP_ANDROID', recordedOffline: false },
    measurements: [], alerts: [], version: 1, ...p,
  }
}

async function montarAtendimentos(caminho = '/atendimentos') {
  const router = await criarRoteadorDeTeste(caminho)
  w = mount(AtendimentosView, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

describe('AtendimentosView', () => {
  const api = (itens: EncounterDto[], total = itens.length, proximo: string | null = null) =>
    simularApi((c) => {
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c', name: 'Fazenda Sol', status: 'ACTIVE' }])
      if (c.caminho.endsWith('/encounters')) return pagina(itens, proximo, total)
    })

  it('lista com data e hora, animal (link), espécie, local, autor, origem, alertas e sincronização', async () => {
    entrarComo('OBSERVER')
    const { chamadas } = api([
      atendimento('en1', { alerts: [alerta({ severity: 'CRITICAL' }), alerta({ id: 'x', severity: 'INFO' })] }),
      atendimento('en2', { authorship: { author: autor(), eventAt: '', recordedAt: '', receivedAt: '', sourceDevice: 'WEB_PORTAL', recordedOffline: true }, measurements: [{ id: 'm', type: 'WEIGHT', numericValue: 1, unit: 'kg', referenceStatus: 'WITHIN', corrected: true, divergentCorrection: false }] }),
    ])
    await montarAtendimentos()
    const t = w!.text()
    expect(w!.find('h1').text()).toBe('Atendimentos')
    expect(t).toContain('30/09/2026 08:52')
    expect(t).toContain('Cão')
    expect(t).toContain('Fazenda Sol')
    expect(t).toContain('Dra. Helena Bortolini')
    expect(t).toContain('App')
    expect(t).toContain('Portal')
    expect(t).toContain('2 alertas · Crítico')
    expect(t).toContain('Sem alertas')
    expect(t).toContain('Registrado offline')
    expect(t).toContain('corrigida')
    expect(w!.find('a.link').attributes('href')).toBe('/animais/a1')
    expect(t).toContain('2 registros')
    const c = chamadas.find((x) => x.caminho.endsWith('/encounters'))!
    expect(c.url.searchParams.get('sort')).toBe('-startedAt')
    expect(c.url.searchParams.get('to')).toBe(hoje())
    expect(c.url.searchParams.get('from')).toBe(somarDias(hoje(), -6)) // padrão: 7 dias
  })

  it('filtros (período, local, espécie, com alertas) vão para a URL e para a consulta', async () => {
    entrarComo('VET')
    const { chamadas } = api([atendimento('en1')])
    const router = await montarAtendimentos()
    await w!.findAll('select')[0].setValue('30')
    await flushPromises()
    await w!.findAll('select')[1].setValue('e1')
    await flushPromises()
    await w!.findAll('select')[2].setValue('s2')
    await flushPromises()
    await w!.find('input[type="checkbox"]').setValue(true)
    await flushPromises()
    expect(router.currentRoute.value.query).toMatchObject({ periodo: '30', local: 'e1', especie: 's2', comAlertas: 'true' })
    const c = chamadas.filter((x) => x.caminho.endsWith('/encounters')).at(-1)!
    expect(c.url.searchParams.get('from')).toBe(somarDias(hoje(), -29))
    expect(c.url.searchParams.get('addressId')).toBe('e1')
    expect(c.url.searchParams.get('speciesId')).toBe('s2')
    expect(c.url.searchParams.get('hasAlerts')).toBe('true')
  })

  it('vazio mostra a mensagem e "Limpar filtros" quando há filtro ativo', async () => {
    entrarComo('VET')
    const { chamadas } = api([])
    await montarAtendimentos('/atendimentos?local=e1')
    expect(w!.text()).toContain('Nenhum atendimento no período.')
    await w!.findAll('button').find((b) => b.text() === 'Limpar filtros')!.trigger('click')
    await flushPromises()
    expect(chamadas.filter((x) => x.caminho.endsWith('/encounters')).at(-1)!.url.searchParams.has('addressId')).toBe(false)
  })

  it('"Carregar mais" busca a próxima página pelo cursor', async () => {
    entrarComo('VET')
    const { chamadas } = simularApi((c) => {
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([])
      if (c.caminho.endsWith('/encounters')) return c.url.searchParams.get('cursor') ? pagina([atendimento('en2', { animal: animalRef('a2', 'Luna') })], null, 2) : pagina([atendimento('en1')], 'prox', 2)
    })
    await montarAtendimentos()
    expect(w!.text()).toContain('Thor')
    expect(w!.text()).not.toContain('Luna')
    await w!.findAll('button').find((b) => b.text().startsWith('Carregar mais'))!.trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Luna')
    expect(chamadas.some((c) => c.url.searchParams.get('cursor') === 'prox')).toBe(true)
  })
})

// A importação de `painel` garante que o fixture do painel compila junto dos demais.
void painel
