import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import FichaAnimalView from '@/views/animais/FichaAnimalView.vue'
import ModalCorrigirAfericao from '@/components/animal/ModalCorrigirAfericao.vue'
import ItemLinhaDoTempo from '@/components/animal/ItemLinhaDoTempo.vue'
import ArvoreGenealogia from '@/components/animal/ArvoreGenealogia.vue'
import { SessaoStore } from '@/stores/SessaoStore'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { validarCorrecao } from '@/utils/correcao'
import { abaDaQuery } from '@/utils/fichaAbas'
import { celulasGenealogia, papelDoCaminho } from '@/utils/genealogia'
import { errosDoEvento, corpoDoEvento, formEventoVazio, textoStatusReprodutivo } from '@/utils/reproducao'
import { corpoDaVersao, errosDaVersao, formVersaoVazio, lerHorarios, textoOcorrencia } from '@/utils/planoAlimentar'
import type { UserMe } from '@/types/usuario'
import type { TimelineItem, TimelineMeasurement } from '@/types/clinico'
import type { GenealogyNode } from '@/types/animal'
import * as helpers from './helpers/portal'

const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })
const pagina = (items: unknown[], nextCursor: string | null = null, totalCount = items.length) => ({ items, nextCursor, totalCount })
const problema = (status: number, slug: string, extra: Record<string, unknown> = {}): Response =>
  new Response(JSON.stringify({ type: `urn:petlives:problem:${slug}`, title: 'Erro', status, ...extra }), { status, headers: { 'Content-Type': 'application/problem+json' } })

const autor = { id: 'v1', name: 'Dra. Helena Bortolini', profile: 'VET' as const }
const autoria = (a = autor) => ({ author: a, eventAt: '2026-09-30T11:52:00Z', recordedAt: '2026-09-30T12:12:00Z', receivedAt: '2026-09-30T12:12:00Z', sourceDevice: 'APP_ANDROID' as const, recordedOffline: false })

const medicao = (extra: Partial<TimelineMeasurement> = {}): TimelineMeasurement => ({
  id: 'm1', encounterId: 'enc1', animalId: 'a1', type: 'WEIGHT', numericValue: 32.1, unit: 'kg', method: 'SCALE', details: {}, note: null, context: 'REST', ageGroup: 'ADULT',
  referenceStatus: 'WITHIN', reference: null, authorship: autoria(), previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false, previousVersions: [], ...extra,
})

function usuario(perfil: UserMe['profile']): UserMe {
  return { id: 'u1', name: 'Fulano', email: 'f@x.br', profile: perfil, tutorId: null, companies: [], addresses: [], effectiveScope: { global: false, companyIds: [], addressIds: [] }, counters: { openSyncConflicts: 0 }, displaySubtitle: '' }
}

let w: VueWrapper | null = null
beforeEach(() => {
  SessaoStore.recriar()
  CatalogoStore.recriar()
  LayoutStore.instancia.limpar()
})
afterEach(() => {
  w?.unmount()
  w = null
  vi.unstubAllGlobals()
})

// ---------------------------------------------------------------- correção exige motivo

describe('correção de registro: motivo obrigatório', () => {
  it('a regra pura exige valor diferente do atual e motivo com 5 a 500 caracteres', () => {
    expect(validarCorrecao('32,1', 32.1, 'troca de dígitos na balança').erroValor).toMatch(/diferente/)
    expect(validarCorrecao('32,4', 32.1, '').valido).toBe(false)
    expect(validarCorrecao('32,4', 32.1, 'curt').erroMotivo).toMatch(/5 caracteres/)
    expect(validarCorrecao('abc', 32.1, 'motivo suficiente aqui').erroValor).toMatch(/número/)
    const ok = validarCorrecao('32,4', 32.1, '  troca de dígitos  ')
    expect(ok).toMatchObject({ valor: 32.4, valido: true })
  })

  it('o modal só habilita "Salvar correção" com valor novo e motivo; o evento leva o motivo aparado', async () => {
    w = mount(ModalCorrigirAfericao, { props: { medicao: medicao(), nomeAnimal: 'Thor' }, attachTo: document.body })
    const salvar = () => Array.from(document.body.querySelectorAll('button')).find((b) => b.textContent?.includes('Salvar correção')) as HTMLButtonElement
    const desabilitado = () => salvar().getAttribute('aria-disabled') === 'true'
    expect(document.body.textContent).toContain('Valor atual')
    expect(document.body.textContent).toContain('32,1 kg')
    expect(document.body.textContent).toContain('A versão original é preservada')
    expect(desabilitado()).toBe(true)

    const valor = document.body.querySelector('#correcao-valor') as HTMLInputElement
    valor.value = '32,4'
    valor.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(desabilitado()).toBe(true) // sem motivo

    const area = document.body.querySelector('textarea') as HTMLTextAreaElement
    area.value = 'troca de dígitos; a balança indicava 32,4 kg.'
    area.dispatchEvent(new Event('input'))
    await flushPromises()
    expect(desabilitado()).toBe(false)

    salvar().click()
    await flushPromises()
    const emitido = w.emitted('confirmar')
    expect(emitido).toHaveLength(1)
    expect(emitido![0][0]).toEqual({ valor: 32.4, motivo: 'troca de dígitos; a balança indicava 32,4 kg.' })
  })

  it('limite rígido volta com a sugestão "Você quis dizer" e usar o valor preenche o campo', async () => {
    w = mount(ModalCorrigirAfericao, {
      props: { medicao: medicao({ type: 'TEMPERATURE', numericValue: 38.5, unit: 'degC' }), limite: { campo: 'numericValue', mensagem: 'Valor impossível para cães (aceito de 30 a 45 °C).', min: 30, max: 45, unidade: '°C', valorRejeitado: 398, sugestao: 39.8 } },
      attachTo: document.body,
    })
    const botao = Array.from(document.body.querySelectorAll('button')).find((b) => b.textContent?.includes('Você quis dizer 39,8 °C'))
    expect(botao).toBeTruthy()
    botao!.click()
    await flushPromises()
    expect((document.body.querySelector('#correcao-valor') as HTMLInputElement).value).toBe('39,8')
  })
})

// ---------------------------------------------------------------- linha do tempo

describe('ItemLinhaDoTempo', () => {
  const item = (m: TimelineMeasurement): TimelineItem => ({
    id: 'i1', kind: 'ENCOUNTER', eventAt: '2026-09-12T13:20:00Z', recordedAt: '2026-09-12T19:05:00Z', receivedAt: '2026-09-12T19:05:00Z', author: autor, sourceDevice: 'WEB_PORTAL', recordedOffline: false,
    corrected: true, divergentCorrection: false,
    encounter: { id: 'enc1', reason: null, status: 'FINISHED', vet: autor, measurements: [m], anamnesis: null },
  })

  it('mostra o valor vigente, a versão original riscada e preservada e o motivo da correção', () => {
    const corrigida = medicao({
      numericValue: 32.1,
      corrected: true,
      previousVersionId: 'm0',
      authorship: { ...autoria({ id: 'v2', name: 'Dr. Marcos Lemos', profile: 'VET' }), sourceDevice: 'WEB_PORTAL' },
      previousVersions: [{ id: 'm0', data: { numericValue: 23.1, unit: 'kg' }, author: autor, eventAt: '2026-09-12T13:20:00Z', recordedAt: '2026-09-12T13:31:00Z', sourceDevice: 'APP_ANDROID', correctionReason: 'troca de dígitos; a balança indicava 32,1 kg.', correctedBy: { id: 'v2', name: 'Dr. Marcos Lemos', profile: 'VET' } }],
    })
    w = mount(ItemLinhaDoTempo, { props: { item: item(corrigida), podeCorrigir: true } })
    expect(w.text()).toContain('32,1 kg')
    expect(w.find('s').text()).toContain('23,1 kg')
    expect(w.text()).toContain('Versão original, preservada')
    expect(w.text()).toContain('Motivo da correção:')
    expect(w.text()).toContain('troca de dígitos')
    expect(w.text()).toContain('Dr. Marcos Lemos (correção)')
    expect(w.text()).toContain('corrigida')
  })

  it('"Corrigir" só aparece com permissão e emite a aferição', async () => {
    w = mount(ItemLinhaDoTempo, { props: { item: item(medicao()), podeCorrigir: false } })
    expect(w.text()).not.toContain('Corrigir')
    await w.setProps({ podeCorrigir: true })
    const botao = w.findAll('button').find((b) => b.text() === 'Corrigir')!
    await botao.trigger('click')
    expect(w.emitted('corrigir')![0][0]).toMatchObject({ id: 'm1' })
  })

  it('valor acima da referência leva o selo "Acima da ref." e item offline leva o selo Offline', () => {
    const it = { ...item(medicao({ type: 'TEMPERATURE', numericValue: 39.8, unit: 'degC', referenceStatus: 'ABOVE' })), recordedOffline: true }
    w = mount(ItemLinhaDoTempo, { props: { item: it } })
    expect(w.text()).toContain('39,8 °C')
    expect(w.text()).toContain('Acima da ref.')
    expect(w.text()).toContain('Offline')
  })
})

// ---------------------------------------------------------------- ficha (Observador x Veterinário)

const animalBase = {
  id: 'a1', name: 'Thor', species: { id: 'sp-cao', code: 'DOG', name: 'Cão' }, breed: { id: 'b1', name: 'Golden retriever' }, breedKind: 'DEFINED', sex: 'MALE',
  birthDate: '2022-03-14', birthDateEstimated: false, ageMonths: 54, address: { id: 'e1', name: 'Clínica-escola Unisul', companyId: 'c1' },
  status: 'ACTIVE', activeAlerts: { critical: 0, warning: 1, info: 0 }, validated: true, version: 3,
  coat: { color: { code: 'GOLDEN', label: 'Dourada' }, pattern: null, hairType: null, markingsDescription: 'mancha branca no peito' },
  identifiers: [{ id: 'i1', type: 'MICROCHIP', value: '985112004771233', appliedAt: null, status: 'ACTIVE' }],
  breedOrigins: [], mother: null, father: null, motherExternal: null, fatherExternal: null, reproductiveStatus: null, completeness: { percent: 90, missing: [] },
  validatedBy: null, validatedAt: null, openConflicts: [], createdAt: '', updatedAt: '',
}
const tutor = { id: 't1', name: 'Rafael Menegazzo', phone: '48999990000', email: null }

const itemDoTutor: TimelineItem = {
  id: 'i9', kind: 'FEEDING_EXECUTION', eventAt: '2026-08-14T10:30:00Z', recordedAt: '2026-08-14T10:41:00Z', receivedAt: '2026-08-14T10:41:00Z',
  author: { id: null, name: null, profile: 'TUTOR' }, sourceDevice: 'TUTOR_PORTAL', recordedOffline: false, corrected: false, divergentCorrection: false,
  feedingExecution: {
    id: 'x1', planItemId: 'pi1', scheduledAt: '2026-08-14T10:30:00Z', status: 'DONE', actualQuantity: 320, notDoneReason: null, authorship: autoria({ id: null, name: null, profile: 'TUTOR' } as never),
    previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false, foodName: 'Ração terapêutica', plannedQuantity: 320, unit: 'g', previousVersions: [],
  },
}

function instalarApi(animalExtra: Record<string, unknown>) {
  const f = vi.fn(async (url: unknown) => {
    const u = String(url)
    if (u.includes('/animals/a1/timeline')) return json(pagina([itemDoTutor], null, 1))
    if (u.includes('/animals/a1/series')) return json({ type: 'WEIGHT', unit: 'kg', current: null, points: [], referenceBand: [] })
    if (u.includes('/animals/a1/vaccinations')) return json(pagina([]))
    if (u.includes('/animals/a1/genealogy')) return json({ root: { animal: { id: 'a1', name: 'Thor', speciesCode: 'DOG', speciesName: 'Cão', sex: 'MALE', birthDate: null, breedName: null }, external: null, inScope: true, mother: null, father: null }, depth: 3, offspring: [] })
    if (u.includes('/alerts')) return json(pagina([]))
    if (u.endsWith('/animals/a1')) return json({ ...animalBase, ...animalExtra })
    return json({ type: 'urn:petlives:problem:not-found', title: 'Não encontrado', status: 404 }, 404)
  })
  vi.stubGlobal('fetch', f)
  return f
}

async function abrirFicha(perfil: UserMe['profile'], rota = '/animais/a1') {
  const store = SessaoStore.recriar()
  await store.pronta
  store.estado.usuario = usuario(perfil)
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/animais/:id', component: FichaAnimalView }, { path: '/:x(.*)*', component: { template: '<div />' } }] })
  await router.push(rota)
  await router.isReady()
  w = mount(FichaAnimalView, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

describe('FichaAnimalView', () => {
  it('Observador: o tutor não aparece (o backend omite), o autor anonimizado vira "Tutor" e não há ações de escrita', async () => {
    instalarApi({ tutor: null, tutorRedacted: true })
    await abrirFicha('OBSERVER')
    expect(w!.text()).toContain('Thor')
    expect(w!.text()).toContain('Golden retriever')
    expect(w!.find('[data-teste="tutor"]').exists()).toBe(false)
    expect(w!.text()).not.toContain('Rafael Menegazzo')
    expect(w!.findAll('dt').map((d) => d.text())).not.toContain('Tutor')
    expect(w!.text()).toContain('Autor: Tutor ·')
    expect(w!.text()).not.toContain('Novo atendimento')
    expect(w!.text()).not.toContain('Editar cadastro')
    expect(w!.findAll('button').some((b) => b.text() === 'Corrigir')).toBe(false)
  })

  it('Veterinário: vê o tutor, "Novo atendimento" e "Editar cadastro"', async () => {
    instalarApi({ tutor, tutorRedacted: false })
    await abrirFicha('VET')
    expect(w!.find('[data-teste="tutor"]').text()).toContain('Rafael Menegazzo')
    expect(w!.text()).toContain('Novo atendimento')
    expect(w!.text()).toContain('Editar cadastro')
    expect(w!.text()).toContain('Microchip 985112004771233')
    expect(w!.text()).toContain('Dourada')
  })

  it('?aba= define a aba inicial e trocar de aba atualiza a query com replace', async () => {
    const f = instalarApi({ tutor, tutorRedacted: false })
    const router = await abrirFicha('VET', '/animais/a1?aba=vacinas')
    expect(f.mock.calls.some(([u]) => String(u).includes('/animals/a1/vaccinations'))).toBe(true)
    expect(w!.text()).toContain('Nenhuma vacina registrada.')
    expect(w!.find('[role="tab"][aria-selected="true"]').text()).toBe('Vacinas')

    const gen = w!.findAll('[role="tab"]').find((t) => t.text() === 'Genealogia')!
    await gen.trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query.aba).toBe('genealogia')
    expect(router.currentRoute.value.path).toBe('/animais/a1')
    expect(w!.find('[role="tab"][aria-selected="true"]').text()).toBe('Genealogia')
  })

  it('aba inválida cai em Histórico', () => {
    expect(abaDaQuery('xyz')).toBe('historico')
    expect(abaDaQuery(['plano-alimentar'])).toBe('plano-alimentar')
    expect(abaDaQuery(undefined)).toBe('historico')
  })
})

describe('AbaHistorico: correção ponta a ponta', () => {
  const itemComPeso: TimelineItem = {
    id: 'i1', kind: 'ENCOUNTER', eventAt: '2026-09-12T13:20:00Z', recordedAt: '2026-09-12T13:31:00Z', receivedAt: '2026-09-12T13:31:00Z', author: autor, sourceDevice: 'APP_ANDROID', recordedOffline: false,
    corrected: false, divergentCorrection: false,
    encounter: { id: 'enc1', reason: null, status: 'FINISHED', vet: autor, measurements: [medicao({ type: 'TEMPERATURE', numericValue: 38.1, unit: 'degC' })], anamnesis: null },
  }

  async function montarAba(corrigir: () => Response) {
    const f = vi.fn(async (url: unknown, _init?: RequestInit) => {
      const u = String(url)
      if (u.includes('/timeline')) return json(pagina([itemComPeso], 'c2', 5))
      if (u.includes('/series')) return json({ type: 'WEIGHT', unit: 'kg', current: null, points: [], referenceBand: [] })
      if (u.includes('/corrections')) return corrigir()
      return json({}, 404)
    })
    vi.stubGlobal('fetch', f)
    const { default: AbaHistorico } = await import('@/views/animais/abas/AbaHistorico.vue')
    w = mount(AbaHistorico, { props: { animal: { id: 'a1', name: 'Thor' } as never, podeCorrigir: true }, attachTo: document.body })
    await flushPromises()
    return f
  }

  async function preencherESalvar() {
    await w!.findAll('button').find((b) => b.text() === 'Corrigir')!.trigger('click')
    await flushPromises()
    const valor = document.body.querySelector('#correcao-valor') as HTMLInputElement
    valor.value = '39,8'
    valor.dispatchEvent(new Event('input'))
    const area = document.body.querySelector('textarea') as HTMLTextAreaElement
    area.value = 'digitei errado, o termômetro marcava 39,8.'
    area.dispatchEvent(new Event('input'))
    await flushPromises()
    ;(Array.from(document.body.querySelectorAll('button')).find((b) => b.textContent?.includes('Salvar correção')) as HTMLButtonElement).click()
    await flushPromises()
  }

  it('mostra "Carregar anteriores (N)" com os itens que faltam', async () => {
    await montarAba(() => json({}))
    expect(w!.text()).toContain('Carregar anteriores (4)')
    expect(w!.text()).toContain('Registros são imutáveis')
  })

  it('posta a correção com o motivo; valor fora da faixa salva mesmo assim e só avisa (não bloqueia)', async () => {
    const f = await montarAba(() => json({ measurement: medicao({ type: 'TEMPERATURE', numericValue: 39.8, unit: 'degC', referenceStatus: 'ABOVE', reference: { min: 37.5, max: 39.2, unit: 'degC', validated: false, rangeCode: 'TEMP', basis: 'REFERENCE_RANGE' }, corrected: true }), alerts: [] }, 201))
    await preencherESalvar()
    const chamada = f.mock.calls.find(([u]) => String(u).includes('/measurements/m1/corrections'))!
    const corpo = JSON.parse(String((chamada[1] as RequestInit).body))
    expect(corpo).toMatchObject({ numericValue: 39.8, unit: 'degC', correctionReason: 'digitei errado, o termômetro marcava 39,8.' })
    expect(document.body.textContent).not.toContain('Salvar correção')
    expect(LayoutStore.instancia.estado.avisos.some((a) => a.texto.includes('Acima da referência') && a.texto.includes('versão original foi preservada'))).toBe(true)
    expect(emitidoAlertas(w!)).toBe(true)
  })

  it('limite rígido (422) bloqueia a correção, mantém o modal aberto e mostra a sugestão', async () => {
    await montarAba(() =>
      problema(422, 'hard-limit-violation', { errors: [{ field: 'numericValue', code: 'HARD_LIMIT', message: 'Valor impossível para cães (aceito de 30 a 45 °C).', min: 30, max: 45, unit: '°C', rejectedValue: 398, suggestion: 39.8 }] }),
    )
    await preencherESalvar()
    expect(document.body.textContent).toContain('Salvar correção')
    expect(document.body.textContent).toContain('Valor impossível para cães')
    expect(document.body.textContent).toContain('Você quis dizer 39,8 °C')
  })
})

const emitidoAlertas = (wr: VueWrapper): boolean => (wr.emitted('alertas-mudaram') ?? []).length > 0

// ---------------------------------------------------------------- genealogia, reprodução e plano (lógica pura)

describe('genealogia', () => {
  const no = (id: string, nome: string, mae: GenealogyNode | null = null, pai: GenealogyNode | null = null): GenealogyNode => ({
    animal: { id, name: nome, speciesCode: 'DOG', speciesName: 'Cão', sex: 'MALE', birthDate: null, breedName: 'Labrador' }, external: null, inScope: true, mother: mae, father: pai,
  })
  const arvore = no('a', 'Thor', no('m', 'Luna', null, { animal: null, external: { name: 'Zeus do Sul', registry: 'CBKC 123' }, inScope: false, mother: null, father: null }), null)

  it('nomeia os papéis e posiciona cada geração na grade', () => {
    expect(papelDoCaminho('M')).toBe('Mãe')
    expect(papelDoCaminho('PM')).toBe('Avó paterna')
    expect(papelDoCaminho('MP')).toBe('Avô materno')
    expect(papelDoCaminho('MMP')).toBe('Bisavô materno')
    const c = celulasGenealogia(arvore, 3)
    const por = Object.fromEntries(c.map((x) => [x.caminho || 'raiz', x]))
    expect(por.raiz).toMatchObject({ geracao: 0, linhaInicial: 1, linhas: 8 })
    expect(por.M).toMatchObject({ tipo: 'animal', nome: 'Luna', linhaInicial: 1, linhas: 4, idLink: 'm' })
    expect(por.P).toMatchObject({ tipo: 'desconhecido', nome: 'Não informado', linhaInicial: 5 })
    expect(por.MP).toMatchObject({ tipo: 'externo', nome: 'Zeus do Sul', idLink: null, linhaInicial: 3, linhas: 2 })
    expect(por.MM.tipo).toBe('desconhecido')
  })

  it('o componente rotula externo como "externo" e só liga nós internos', () => {
    w = mount(ArvoreGenealogia, { props: { raiz: arvore }, global: { stubs: { RouterLink: { props: ['to'], template: '<a :href="to"><slot /></a>' } } } })
    expect(w.text()).toContain('externo')
    expect(w.text()).toContain('Não informado')
    expect(w.findAll('a').map((a) => a.attributes('href'))).toEqual(expect.arrayContaining(['/animais/m']))
    expect(w.findAll('a').some((a) => a.text().includes('Zeus do Sul'))).toBe(false)
  })
})

describe('reprodução e plano alimentar', () => {
  it('status derivado em pt-BR', () => {
    const t = textoStatusReprodutivo({ status: 'PREGNANT', sinceEventId: 'e', since: '2026-08-24', expectedBirthDate: '2026-10-14', gestationDay: 51, gestationLengthDays: 65 })
    expect(t.titulo).toBe('Gestante · dia 51 de 65')
    expect(t.apoio).toBe('Parto previsto 14/10/2026')
    expect(textoStatusReprodutivo({ status: 'NOT_APPLICABLE', sinceEventId: null, since: null, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }).titulo).toBe('Sem status reprodutivo')
  })

  it('parto: total = vivos + natimortos e filhotes nomeados viram offspring', () => {
    const f = { ...formEventoVazio('2026-10-14T09:00'), type: 'BIRTH' as const, vivos: '2', natimortos: '1', filhotes: [{ nome: 'Bolt', sexo: 'MALE' as const }, { nome: '', sexo: 'UNKNOWN' as const }] }
    expect(errosDoEvento(f)).toEqual({})
    const corpo = corpoDoEvento(f, 'a1', 'id1')
    expect(corpo).toMatchObject({ animalId: 'a1', type: 'BIRTH', offspringAlive: 2, offspringStillborn: 1, offspringTotal: 3 })
    expect(corpo.offspring).toEqual([{ name: 'Bolt', sex: 'MALE' }])
    expect(errosDoEvento({ ...f, vivos: '1', filhotes: [{ nome: 'A', sexo: 'MALE' }, { nome: 'B', sexo: 'MALE' }] }).filhotes).toMatch(/mais filhotes/)
    expect(errosDoEvento({ ...formEventoVazio('2026-10-14T09:00'), type: 'PREGNANCY_DIAGNOSIS' })).toMatchObject({ metodo: expect.any(String), resultado: expect.any(String) })
  })

  it('horários, versão do plano (motivo só em nova versão) e textos das ocorrências', () => {
    expect(lerHorarios('7h, 19:30')).toEqual(['07:00', '19:30'])
    expect(lerHorarios('25:00')).toBeNull()
    const f = { ...formVersaoVazio(), itens: [{ foodId: 'fd', quantidade: '320', unidade: 'g' as const, horarios: '07:00, 19:00', notas: '' }] }
    expect(errosDaVersao(f, false)).toEqual({})
    expect(errosDaVersao(f, true).changeReason).toBeTruthy()
    expect(corpoDaVersao({ ...f, changeReason: 'ajuste de dose' }, '2026-10-01T12:00:00Z').items[0]).toMatchObject({ quantity: 320, scheduleTimes: ['07:00', '19:00'] })

    const base = { planItemId: 'i', planVersionId: 'v', food: { id: 'f', name: 'Ração' }, plannedQuantity: 320, unit: 'g', scheduledAt: '2026-10-01T15:00:00Z', lateMinutes: null, execution: null }
    expect(textoOcorrencia({ ...base, state: 'PENDING' })).toBe('pendente')
    expect(textoOcorrencia({ ...base, state: 'LATE', lateMinutes: 90 })).toBe('atrasada 1 h 30 min')
    expect(textoOcorrencia({ ...base, state: 'LATE', lateMinutes: 40 })).toBe('pendente') // tolerância de 60 min (REV-14)
  })
})

// ---------------------------------------------------------------- alertas do animal (LinhaAlerta + services/alertas)

describe('FichaAnimalView: alertas ativos com interface otimista', () => {
  const { alerta: novoAlerta, simularApi, problema: problemaApi, CATALOGO } = helpers
  const base = { ...animalBase, tutor, tutorRedacted: false }

  /** `acao` responde L4/L5/L6; o resto da ficha responde vazio. Devolve as chamadas feitas. */
  function instalar(acao: (caminho: string) => unknown | Promise<unknown>) {
    return simularApi((c) => {
      if (c.caminho.endsWith('/alerts') && c.metodo === 'GET') return pagina([novoAlerta()])
      if (/\/alerts\/al1\/(acknowledge|resolve|dismiss)$/.test(c.caminho)) return acao(c.caminho)
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.includes('/timeline')) return pagina([])
      if (c.caminho.includes('/series')) return { type: 'WEIGHT', unit: 'kg', current: null, points: [], referenceBand: [] }
      if (c.caminho.endsWith('/animals/a1')) return base
      return undefined
    })
  }
  const botao = (rotulo: string) => w!.findAll('button').find((b) => b.text() === rotulo)
  const avisos = () => LayoutStore.instancia.estado.avisos.map((a) => a.texto)

  it('Reconhecer marca a linha na hora e confirma com toast; o POST leva baseVersion', async () => {
    let liberar!: (r: unknown) => void
    const { chamadas } = instalar(() => new Promise((r) => (liberar = r)))
    await abrirFicha('VET')
    expect(w!.text()).toContain('temperatura 39,8 °C')
    await botao('Reconhecer')!.trigger('click')
    await flushPromises()
    expect(botao('Reconhecer')).toBeUndefined() // otimista: já está reconhecido
    liberar({ ...novoAlerta(), state: 'ACKNOWLEDGED', version: 2 })
    await flushPromises()
    const post = chamadas.find((c) => c.metodo === 'POST')!
    expect(post.caminho).toMatch(/\/alerts\/al1\/acknowledge$/)
    expect(post.corpo).toEqual({ baseVersion: 1 })
    expect(avisos()).toContain('Alerta reconhecido.')
  })

  it('falha do servidor desfaz a mudança e avisa', async () => {
    instalar(() => problemaApi(500, 'internal'))
    await abrirFicha('VET')
    await botao('Reconhecer')!.trigger('click')
    await flushPromises()
    expect(botao('Reconhecer')).toBeDefined() // voltou a OPEN
    expect(w!.text()).toContain('temperatura 39,8 °C')
    expect(avisos().length).toBeGreaterThan(0)
  })

  it('Resolver retira a linha e manda a observação; 409 recarrega a lista', async () => {
    let resposta: unknown = { ...novoAlerta(), state: 'RESOLVED', version: 2 }
    const { chamadas } = instalar(() => resposta)
    await abrirFicha('VET')
    await botao('Resolver')!.trigger('click')
    await w!.find('textarea').setValue('  trocado o termômetro  ')
    await w!.find('form.resolver').trigger('submit')
    await flushPromises()
    expect(chamadas.find((c) => c.metodo === 'POST')!.corpo).toEqual({ note: 'trocado o termômetro', baseVersion: 1 })
    expect(w!.text()).not.toContain('temperatura 39,8 °C')
    expect(avisos()).toContain('Alerta resolvido.')

    resposta = problemaApi(409, 'version-conflict')
    const antes = chamadas.filter((c) => c.metodo === 'GET' && c.caminho.endsWith('/alerts')).length
    await (w!.vm as unknown as { resolver: (a: unknown, n: string) => Promise<void> }).resolver(novoAlerta(), '')
    await flushPromises()
    expect(chamadas.filter((c) => c.metodo === 'GET' && c.caminho.endsWith('/alerts')).length).toBeGreaterThan(antes)
    expect(w!.text()).toContain('temperatura 39,8 °C') // a lista voltou a refletir o servidor
  })

  it('Descartar usa o motivo do catálogo, retira a linha e deixa o erro no modal quando falha', async () => {
    let resposta: unknown = problemaApi(500, 'internal')
    const { chamadas } = instalar(() => resposta)
    await abrirFicha('VET')
    const vm = w!.vm as unknown as { abrirDescarte: (a: unknown) => Promise<void>; confirmarDescarte: (d: { reasonCode: string; note: string }) => Promise<void>; descartando: unknown; erroDescarte: string }
    await vm.abrirDescarte(novoAlerta())
    await vm.confirmarDescarte({ reasonCode: 'DR-02', note: '' })
    await flushPromises()
    expect(vm.descartando).not.toBeNull() // modal segue aberto
    expect(vm.erroDescarte).not.toBe('')
    expect(w!.text()).toContain('temperatura 39,8 °C') // linha voltou

    resposta = { ...novoAlerta(), state: 'DISMISSED', version: 2 }
    await vm.confirmarDescarte({ reasonCode: 'DR-02', note: '' })
    await flushPromises()
    expect(vm.descartando).toBeNull()
    expect(chamadas.filter((c) => c.caminho.endsWith('/dismiss')).pop()!.corpo).toEqual({ reasonCode: 'DR-02', baseVersion: 1 })
    expect(w!.text()).not.toContain('temperatura 39,8 °C')
  })

  it('Observador vê os alertas sem nenhuma ação de tratar', async () => {
    instalar(() => undefined)
    await abrirFicha('OBSERVER')
    expect(w!.text()).toContain('temperatura 39,8 °C')
    expect(['Reconhecer', 'Resolver', 'Descartar…'].some((r) => botao(r))).toBe(false)
  })
})
