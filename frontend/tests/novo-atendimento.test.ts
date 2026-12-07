import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import NovoAtendimentoView from '@/views/atendimentos/NovoAtendimentoView.vue'
import { SessaoStore } from '@/stores/SessaoStore'
import { CatalogoStore } from '@/stores/CatalogoStore'

const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })
const problema = (status: number, corpo: Record<string, unknown>): Response =>
  new Response(JSON.stringify({ title: 't', status, ...corpo }), { status, headers: { 'Content-Type': 'application/problem+json' } })

const animal = {
  id: 'a1', name: 'Thor', species: { id: 'sp-cao', code: 'DOG', name: 'Cão' }, breed: { id: 'b1', name: 'Golden retriever' }, breedKind: 'DEFINED', sex: 'MALE',
  birthDate: '2022-03-14', birthDateEstimated: false, ageMonths: 54, address: { id: 'e1', name: 'Clínica-escola Unisul', companyId: 'c1' }, tutor: null, tutorRedacted: false,
  status: 'ACTIVE', activeAlerts: { critical: 0, warning: 0, info: 0 }, validated: true, version: 3,
  coat: { color: null, pattern: null, hairType: null, markingsDescription: null }, identifiers: [], breedOrigins: [], mother: null, father: null, motherExternal: null, fatherExternal: null,
  reproductiveStatus: null, completeness: { percent: 90, missing: [] }, validatedBy: null, validatedAt: null, openConflicts: [], createdAt: '', updatedAt: '',
}

const catalogos = {
  version: 1,
  species: [{ id: 'sp-cao', code: 'DOG', name: 'Cão', namePlural: 'Cães', bcsScaleCode: 'DOG_1_9', neonateMaxDays: 14, youngMaxDays: 365, displayOrder: 1 }],
  breeds: [], coatColors: [], vaccines: [], foods: [],
  bcsScales: [{ id: 'e1', code: 'DOG_1_9', speciesId: 'sp-cao', aptitude: null, name: 'ECC cães', minScore: 1, maxScore: 9, step: 1, idealMin: 4, idealMax: 5 }],
  hydrationReferences: [], anamnesisTemplates: [], dismissReasons: [],
}

const autoria = { author: { id: 'v1', name: 'Dra. Helena', profile: 'VET' }, eventAt: '2026-09-30T11:52:00Z', recordedAt: '2026-09-30T12:00:00Z', receivedAt: '2026-09-30T12:00:00Z', sourceDevice: 'WEB_PORTAL', recordedOffline: false }
const encontro = {
  id: 'enc1', animal: { id: 'a1', name: 'Thor', speciesCode: 'DOG', speciesName: 'Cão' }, address: animal.address, vet: autoria.author, reason: null, notes: null, status: 'OPEN',
  startedAt: '2026-09-30T11:52:00Z', finishedAt: null, authorship: autoria, measurements: [], anamnesis: null, alerts: [], version: 1,
  references: [
    { quantity: 'TEMPERATURE', min: 37.5, max: 39.2, unit: 'degC', basis: 'REFERENCE_RANGE', rangeCode: 'TEMP-CAN', validated: false, temperatureRoute: 'RECTAL' },
    { quantity: 'HEART_RATE', min: 60, max: 140, unit: 'bpm', basis: 'REFERENCE_RANGE', rangeCode: 'FC-CAN', validated: false, temperatureRoute: null },
  ],
}

function medicao(corpo: Record<string, unknown>, status: string) {
  return {
    id: corpo.id, encounterId: 'enc1', animalId: 'a1', type: corpo.type, numericValue: corpo.numericValue, unit: corpo.unit, method: corpo.method ?? null, details: corpo.details ?? {},
    note: corpo.note ?? null, context: 'REST', ageGroup: 'ADULT', referenceStatus: status,
    reference: { min: 37.5, max: 39.2, unit: 'degC', validated: false, rangeCode: 'TEMP-CAN', basis: 'REFERENCE_RANGE' },
    authorship: autoria, previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false,
  }
}

let corpos: Array<Record<string, unknown>>
let aoMedir: (corpo: Record<string, unknown>) => Response

function instalarApi() {
  corpos = []
  const f = vi.fn(async (url: unknown, init?: RequestInit) => {
    const u = String(url)
    const metodo = init?.method ?? 'GET'
    if (u.endsWith('/animals/a1')) return json(animal)
    if (u.endsWith('/catalogs')) return json(catalogos)
    if (u.endsWith('/encounters') && metodo === 'POST') return json(encontro, 201)
    if (u.endsWith('/encounters/enc1/measurements')) {
      const corpo = JSON.parse(String(init?.body))
      corpos.push(corpo)
      return aoMedir(corpo)
    }
    return problema(404, { type: 'urn:petlives:problem:not-found' })
  })
  vi.stubGlobal('fetch', f)
  return f
}

let w: VueWrapper | null = null

async function montar() {
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/animais/:id/atendimentos/novo', component: NovoAtendimentoView }, { path: '/:x(.*)*', component: { template: '<div />' } }] })
  await router.push('/animais/a1/atendimentos/novo')
  await router.isReady()
  w = mount(NovoAtendimentoView, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

async function digitar(id: string, valor: string) {
  const campo = w!.get(`#${id}`)
  await campo.setValue(valor)
  await campo.trigger('blur')
  await flushPromises()
}

const botaoFinalizar = () => w!.findAll('button').find((b) => b.text().includes('Finalizar atendimento'))!

beforeEach(() => {
  SessaoStore.recriar()
  CatalogoStore.recriar()
})
afterEach(() => {
  w?.unmount()
  w = null
  vi.unstubAllGlobals()
})

describe('NovoAtendimentoView: abertura e referências', () => {
  it('abre o atendimento com id UUID e mostra a referência vinda da API antes de gravar', async () => {
    const f = instalarApi()
    aoMedir = () => problema(500, {})
    await montar()
    const post = f.mock.calls.find(([u, i]) => String(u).endsWith('/encounters') && (i as RequestInit)?.method === 'POST')!
    const corpo = JSON.parse(String((post[1] as RequestInit).body))
    expect(corpo.animalId).toBe('a1')
    expect(corpo.id).toMatch(/^[0-9a-f-]{36}$/)
    expect(w!.text()).toContain('ref. 37,5 a 39,2 °C')
    expect(w!.text()).toContain('ref. 60 a 140 bpm')
    expect(w!.text()).toContain('Thor')
  })

  it('sem nada registrado, Finalizar fica desabilitado e explica o motivo', async () => {
    instalarApi()
    aoMedir = () => problema(500, {})
    await montar()
    expect(botaoFinalizar().attributes('aria-disabled')).toBe('true')
    expect(w!.text()).toContain('Registre ao menos uma aferição, anamnese ou observação')
  })
})

describe('NovoAtendimentoView: limite rígido (1C)', () => {
  it('mostra mensagem, sugestão e bloqueia Finalizar; "Usar valor" regrava com 39,8', async () => {
    instalarApi()
    aoMedir = (corpo) =>
      corpo.numericValue === 398
        ? problema(422, {
            type: 'urn:petlives:problem:hard-limit-violation',
            detail: 'Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.',
            errors: [{ field: 'numericValue', code: 'HARD_LIMIT', message: 'Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.', rejectedValue: 398, min: 30, max: 45, unit: 'degC', suggestion: 39.8 }],
          })
        : json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()

    await digitar('af-TEMPERATURE-valor', '398')
    expect(w!.get('[role="alert"]').text()).toContain('aceito de 30 a 45 °C')
    const sugestao = w!.findAll('button').find((b) => b.text().includes('Você quis dizer 39,8 °C? Usar valor'))
    expect(sugestao).toBeTruthy()
    expect(w!.get('#af-TEMPERATURE-valor').attributes('aria-invalid')).toBe('true')
    expect(botaoFinalizar().attributes('aria-disabled')).toBe('true')
    expect(w!.text()).toContain('Corrija o valor impossível')
    expect(corpos).toHaveLength(1)

    await sugestao!.trigger('click')
    await flushPromises()
    expect(corpos).toHaveLength(2)
    expect(corpos[1].numericValue).toBe(39.8)
    expect(w!.find('[role="alert"]').exists()).toBe(false)
    expect(w!.text()).not.toContain('Valor impossível')
    expect(botaoFinalizar().attributes('aria-disabled')).toBeUndefined()
  })

  it('aceita vírgula decimal e envia unidade SI e via padrão retal', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()
    await digitar('af-TEMPERATURE-valor', '38,6')
    expect(corpos[0]).toMatchObject({ type: 'TEMPERATURE', numericValue: 38.6, unit: 'degC', method: 'RECTAL', context: 'REST' })
    expect(corpos[0].eventAt).toMatch(/Z$/)
  })
})

describe('NovoAtendimentoView: fora da faixa (1B) nunca bloqueia', () => {
  it('mostra linha âmbar, sinalização de apoio com Reaferir e Manter e anotar, e mantém Finalizar habilitado', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'ABOVE'), alerts: [] }, 201)
    await montar()
    await digitar('af-TEMPERATURE-valor', '40,1')

    expect(w!.text()).toContain('Acima da referência (ref. 37,5 a 39,2 °C)')
    expect(w!.text()).toContain('Sinalização de apoio')
    expect(w!.text()).toContain('A conduta é sua e o registro não é bloqueado')
    const rotulos = w!.findAll('button').map((b) => b.text())
    expect(rotulos).toContain('Reaferir')
    expect(rotulos).toContain('Manter e anotar')
    expect(botaoFinalizar().attributes('aria-disabled')).toBeUndefined()
  })

  it('"Manter e anotar" exige a nota e reenvia a mesma aferição com `note`', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'ABOVE'), alerts: [] }, 201)
    await montar()
    await digitar('af-TEMPERATURE-valor', '40,1')

    await w!.findAll('button').find((b) => b.text() === 'Manter e anotar')!.trigger('click')
    await w!.find('form').trigger('submit')
    expect(w!.text()).toContain('Escreva a anotação')
    expect(corpos).toHaveLength(1)

    await w!.get('form textarea').setValue('Animal agitado durante a coleta')
    await w!.find('form').trigger('submit')
    await flushPromises()
    expect(corpos).toHaveLength(2)
    expect(corpos[1]).toMatchObject({ numericValue: 40.1, note: 'Animal agitado durante a coleta' })
  })

  it('"Reaferir" limpa o campo e some com o aviso', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'ABOVE'), alerts: [] }, 201)
    await montar()
    await digitar('af-TEMPERATURE-valor', '40,1')
    await w!.findAll('button').find((b) => b.text() === 'Reaferir')!.trigger('click')
    await flushPromises()
    expect((w!.get('#af-TEMPERATURE-valor').element as HTMLInputElement).value).toBe('')
    expect(w!.text()).not.toContain('Sinalização de apoio')
  })
})

describe('NovoAtendimentoView: atendimento aberto', () => {
  it('409 encounter-already-open retoma o atendimento existente', async () => {
    const f = vi.fn(async (url: unknown, init?: RequestInit) => {
      const u = String(url)
      if (u.endsWith('/animals/a1')) return json(animal)
      if (u.endsWith('/catalogs')) return json(catalogos)
      if (u.endsWith('/encounters') && init?.method === 'POST')
        return problema(409, { type: 'urn:petlives:problem:encounter-already-open', detail: 'Já existe o atendimento 0192f3a4-1b2c-7d3e-8f90-a1b2c3d4e5f6 aberto para este animal.' })
      if (u.endsWith('/encounters/0192f3a4-1b2c-7d3e-8f90-a1b2c3d4e5f6')) return json({ ...encontro, id: '0192f3a4-1b2c-7d3e-8f90-a1b2c3d4e5f6' })
      return problema(404, {})
    })
    vi.stubGlobal('fetch', f)
    await montar()
    expect(w!.text()).toContain('Você retomou um atendimento aberto')
  })
})

const FAIXAS_HIDRATACAO = [
  { id: 'h1', code: 'HYD-01', minPercent: 0, maxPercent: 5, signs: 'Sem sinais clínicos detectáveis', rule: { mucousMembranes: 'MOIST', skinTurgor: 'NORMAL', crtMaxSeconds: 2, enophthalmos: false } },
  { id: 'h2', code: 'HYD-02', minPercent: 5, maxPercent: 6, signs: 'Mucosas levemente secas', rule: { mucousMembranes: 'TACKY', skinTurgor: 'NORMAL' } },
  { id: 'h3', code: 'HYD-03', minPercent: 6, maxPercent: 8, signs: 'Turgor diminuído', rule: { skinTurgor: 'DECREASED', crtMinSeconds: 2, crtMaxSeconds: 3 } },
  { id: 'h4', code: 'HYD-04', minPercent: 8, maxPercent: 10, signs: 'Turgor muito diminuído', rule: { skinTurgor: 'MARKEDLY_DECREASED', enophthalmos: true, mucousMembranes: 'DRY' } },
  { id: 'h5', code: 'HYD-05', minPercent: 10, maxPercent: 12, signs: 'Sinais anteriores + TPC > 3 s', rule: { skinTurgor: 'MARKEDLY_DECREASED', enophthalmos: true, crtMinSeconds: 3.01 } },
  { id: 'h6', code: 'HYD-06', minPercent: 12, maxPercent: 15, signs: 'Choque', rule: null },
]

describe('NovoAtendimentoView: hidratação (R-02, R-03) e contador (R-01)', () => {
  const hidratacoes = () => corpos.filter((c) => c.type === 'HYDRATION')
  const painel = () => w!.get('.hidratacao')
  const nivel = (texto: string) => painel().findAll('[role="radio"]').find((b) => b.text().startsWith(texto))!
  const registrar = () => painel().findAll('button').find((b) => b.text() === 'Registrar hidratação')!

  beforeEach(() => {
    catalogos.hydrationReferences = FAIXAS_HIDRATACAO as never
  })
  afterEach(() => {
    catalogos.hydrationReferences = []
  })

  it('escolher nível e sinais não grava nada; "Registrar hidratação" envia UMA aferição só com os sinais marcados', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()

    await nivel('Moderada').trigger('click')
    await nivel('Grave').trigger('click')
    await painel().findAll('select')[0].setValue('MARKEDLY_DECREASED') // turgor
    await flushPromises()
    expect(hidratacoes()).toHaveLength(0)

    await registrar().trigger('click')
    await flushPromises()
    expect(hidratacoes()).toHaveLength(1)
    // Grave -> primeira faixa do nível (8–10 %): ponto médio 9 %; mucosas, enoftalmia e TPC não foram observados
    expect(hidratacoes()[0]).toMatchObject({ type: 'HYDRATION', numericValue: 9, unit: 'percent', details: { skinTurgor: 'MARKEDLY_DECREASED' } })
    const d = hidratacoes()[0].details as Record<string, unknown>
    expect(Object.keys(d)).toEqual(['skinTurgor'])

    // depois de registrada, não há segundo envio (mudança é correção, com motivo)
    await registrar().trigger('click')
    await flushPromises()
    expect(hidratacoes()).toHaveLength(1)
    expect(painel().text()).toContain('corrija a aferição informando o motivo')
  })

  it('só o nível, sem sinais: details vazio (nenhum turgor, mucosa, enoftalmia ou TPC inventado)', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()
    await nivel('Sem desidratação').trigger('click')
    await registrar().trigger('click')
    await flushPromises()
    expect(hidratacoes()).toHaveLength(1)
    expect(hidratacoes()[0].numericValue).toBe(0)
    expect(hidratacoes()[0].details).toEqual({})
  })

  it('hidratação composta e não confirmada é gravada uma única vez ao finalizar', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()
    await nivel('Leve').trigger('click')
    await flushPromises()
    expect(hidratacoes()).toHaveLength(0)
    await botaoFinalizar().trigger('click')
    await flushPromises()
    expect(hidratacoes()).toHaveLength(1)
    expect(hidratacoes()[0]).toMatchObject({ numericValue: 5.5, details: {} })
  })

  it('"Usar valor" do contador envia o valor projetado e countSeconds com os segundos realmente contados', async () => {
    instalarApi()
    aoMedir = (corpo) => json({ measurement: medicao(corpo, 'WITHIN'), alerts: [] }, 201)
    await montar()
    ;(w!.vm as unknown as { usarContagem(r: unknown): void }).usarContagem({ modo: 'FC', valor: 51, janelaSeg: 15, segundos: 7, toques: 6 })
    await flushPromises()
    const fc = corpos.find((c) => c.type === 'HEART_RATE')!
    expect(fc).toMatchObject({ numericValue: 51, details: { countSeconds: 7, rawCount: 6 } })
  })
})
