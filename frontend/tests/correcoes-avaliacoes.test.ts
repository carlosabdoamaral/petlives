import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import ModalCorrigirEvento from '@/components/animal/ModalCorrigirEvento.vue'
import ModalCorrigirExecucao from '@/components/animal/ModalCorrigirExecucao.vue'
import ModalCorrigirVacina from '@/components/animal/ModalCorrigirVacina.vue'
import { criarRouter } from '@/router'
import { decidirNavegacao } from '@/router/guarda'
import { ambiente } from '@/services/ambiente'
import { corrigirExecucao } from '@/services/planoAlimentar'
import { corrigirEventoReprodutivo } from '@/services/reproducao'
import { corrigirVacinacao } from '@/services/vacinas'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { EnvironmentAssessmentDto } from '@/types/ambiente'
import type { FeedingOccurrence } from '@/types/planoAlimentar'
import type { ReproductiveEventDto } from '@/types/reproducao'
import type { VaccinationDto } from '@/types/vacinas'
import { avaliacaoMaisRecente } from '@/utils/avaliacaoAmbiental'
import { agruparVersoes } from '@/utils/versoes'
import AvaliacoesAmbientaisView from '@/views/cadastros/AvaliacoesAmbientaisView.vue'
import AvaliacaoAmbientalView from '@/views/cadastros/AvaliacaoAmbientalView.vue'
import { animalRef, autor, entrarComo, pagina, simularApi } from './helpers/portal'

const autoria = { author: autor(), eventAt: '2026-09-30T11:52:00Z', recordedAt: '2026-09-30T12:12:00Z', receivedAt: '2026-09-30T12:12:00Z', sourceDevice: 'WEB_PORTAL' as const, recordedOffline: false }

const vacina: VaccinationDto = {
  id: 'vc1', animal: animalRef(), vaccine: { id: 'vac1', code: 'V10', name: 'V10' }, doseKind: 'BOOSTER', doseLabel: 'Reforço', doseNumber: null,
  milkWithdrawalDays: null, meatWithdrawalDays: null, withdrawalEndsAt: null, manufacturer: null, lotNumber: 'L123', lotExpiryDate: '2027-01-01', route: null, bodySite: null,
  responsibleVet: autor(), nextDoseDueDate: '2027-09-30', nextDoseAdjusted: false, authorship: autoria, previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false,
}

const evento: ReproductiveEventDto = {
  id: 'ev1', animal: animalRef(), type: 'HEAT', sire: null, sireExternal: null, semenCode: null, technicianName: null, diagnosisMethod: null, diagnosisResult: null,
  gestationalAgeDays: null, expectedBirthDate: null, birthType: null, offspringTotal: null, offspringAlive: null, offspringStillborn: null, offspring: [], note: null,
  authorship: autoria, previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false,
}

const ocorrencia: FeedingOccurrence = {
  planItemId: 'pi1', planVersionId: 'pv1', food: { id: 'f1', name: 'Ração terapêutica' }, plannedQuantity: 320, unit: 'g', scheduledAt: '2026-09-30T10:30:00Z', state: 'DONE', lateMinutes: null,
  execution: { id: 'x1', planItemId: 'pi1', scheduledAt: '2026-09-30T10:30:00Z', status: 'DONE', actualQuantity: null, notDoneReason: null, authorship: autoria, previousVersionId: null, correctionReason: null, divergentCorrection: false, corrected: false } as never,
}

const avaliacao = (id: string, eventAt: string, extra: Partial<EnvironmentAssessmentDto> = {}): EnvironmentAssessmentDto => ({
  id, address: { id: 'e1', name: 'Fazenda Sol', companyId: 'c1' }, overallNote: null, items: [], summary: { adequate: 8, partial: 1, inadequate: 0, notApplicable: 0 },
  index: { score: 82, band: 'GOOD' }, alerts: [], authorship: { ...autoria, eventAt }, previousVersionId: null, correctionReason: null, corrected: false, ...extra,
})

let w: VueWrapper | null = null
beforeEach(() => {
  LayoutStore.instancia.limpar()
})
afterEach(() => {
  w?.unmount()
  w = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

const salvar = (): HTMLButtonElement => Array.from(document.body.querySelectorAll('button')).find((b) => b.textContent?.includes('Salvar correção')) as HTMLButtonElement
const desabilitado = (): boolean => salvar().getAttribute('aria-disabled') === 'true'
async function escreverMotivo(texto: string): Promise<void> {
  const area = document.body.querySelector('#correcao-motivo') as HTMLTextAreaElement
  area.value = texto
  area.dispatchEvent(new Event('input'))
  await flushPromises()
}

// ---------------------------------------------------------------- R3 a R5: modais

describe('modais de correção R3, R4 e R5', () => {
  it('R3: só habilita com motivo de 5 a 500 caracteres e emite o corpo da criação + correctionReason', async () => {
    w = mount(ModalCorrigirVacina, { props: { vacina, nomeAnimal: 'Thor' }, attachTo: document.body })
    expect(desabilitado()).toBe(true)
    await escreverMotivo('abcd')
    expect(desabilitado()).toBe(true)
    await escreverMotivo('lote digitado errado')
    expect(desabilitado()).toBe(false)
    salvar().click()
    await flushPromises()
    const corpo = w.emitted('confirmar')![0][0] as Record<string, unknown>
    expect(corpo).toMatchObject({ animalId: 'a1', vaccineId: 'vac1', doseKind: 'BOOSTER', lotNumber: 'L123', eventAt: '2026-09-30T11:52:00Z', correctionReason: 'lote digitado errado' })
    expect(typeof corpo.id).toBe('string')
  })

  it('R4: o corpo da correção do evento leva correctionReason e nunca offspring', async () => {
    w = mount(ModalCorrigirEvento, { props: { evento, nomeAnimal: 'Thor' }, attachTo: document.body })
    expect(desabilitado()).toBe(true)
    await escreverMotivo('data lançada no dia errado')
    expect(desabilitado()).toBe(false)
    salvar().click()
    await flushPromises()
    const corpo = w.emitted('confirmar')![0][0] as Record<string, unknown>
    expect(corpo).toMatchObject({ animalId: 'a1', type: 'HEAT', eventAt: '2026-09-30T11:52:00Z', correctionReason: 'data lançada no dia errado' })
    expect(corpo).not.toHaveProperty('offspring')
  })

  it('R5: o corpo da correção da marcação leva status, planItemId, scheduledAt e correctionReason', async () => {
    w = mount(ModalCorrigirExecucao, { props: { ocorrencia, nomeAnimal: 'Thor' }, attachTo: document.body })
    expect(desabilitado()).toBe(true)
    await escreverMotivo('marquei sem querer')
    expect(desabilitado()).toBe(false)
    salvar().click()
    await flushPromises()
    const corpo = w.emitted('confirmar')![0][0] as Record<string, unknown>
    expect(corpo).toMatchObject({ planItemId: 'pi1', scheduledAt: '2026-09-30T10:30:00Z', status: 'DONE', correctionReason: 'marquei sem querer' })
    expect(typeof corpo.eventAt).toBe('string')
  })
})

describe('serviços de correção R3 a R6', () => {
  it('fazem POST em /{recurso}/{id}/corrections com o corpo recebido', async () => {
    const { chamadas } = simularApi(() => ({}))
    await corrigirVacinacao('vc1', { animalId: 'a1', vaccineId: 'vac1', doseKind: 'BOOSTER', lotNumber: 'L1', eventAt: '2026-09-30T11:52:00Z', correctionReason: 'motivo válido' })
    await corrigirEventoReprodutivo('ev1', { animalId: 'a1', type: 'HEAT', eventAt: '2026-09-30T11:52:00Z', correctionReason: 'motivo válido' })
    await corrigirExecucao('x1', { planItemId: 'pi1', scheduledAt: '2026-09-30T10:30:00Z', status: 'DONE', eventAt: '2026-09-30T11:00:00Z', correctionReason: 'motivo válido' })
    await ambiente.corrigir('as1', { addressId: 'e1', items: [], correctionReason: 'motivo válido' } as never)
    expect(chamadas.map((c) => `${c.metodo} ${c.caminho}`)).toEqual([
      'POST /web/v1/vaccinations/vc1/corrections',
      'POST /web/v1/reproductive-events/ev1/corrections',
      'POST /web/v1/feeding-executions/x1/corrections',
      'POST /web/v1/environment-assessments/as1/corrections',
    ])
    for (const c of chamadas) expect(c.corpo).toMatchObject({ correctionReason: 'motivo válido' })
  })
})

describe('AbaVacinas: correção R3', () => {
  const original = { ...vacina, id: 'vc0', lotNumber: 'L-ERRADO' }
  const corrigida = { ...vacina, id: 'vc1', previousVersionId: 'vc0', corrected: true, correctionReason: 'lote digitado errado' }

  async function abrir(podeCorrigir: boolean) {
    const { chamadas } = simularApi((c) => {
      if (c.metodo === 'POST' && c.caminho.endsWith('/vaccinations/vc1/corrections')) return { ...corrigida, id: 'vc2', previousVersionId: 'vc1' }
      if (c.caminho.endsWith('/animals/a1/vaccinations')) return pagina([corrigida, original])
      if (c.caminho.endsWith('/catalogs')) return { vaccines: [] }
      return undefined
    })
    const { default: AbaVacinas } = await import('@/views/animais/abas/AbaVacinas.vue')
    w = mount(AbaVacinas, { props: { animal: { id: 'a1', name: 'Thor' } as never, podeCorrigir }, global: { plugins: [criarRouter(createMemoryHistory())] }, attachTo: document.body })
    await flushPromises()
    return chamadas
  }

  it('mostra o selo "corrigida", o motivo e a original preservada sem ação de corrigir', async () => {
    await abrir(true)
    expect(w!.text()).toContain('corrigida')
    expect(w!.text()).toContain('Versão original, preservada')
    expect(w!.text()).toContain('L-ERRADO')
    expect(w!.text()).toContain('lote digitado errado')
    expect(w!.findAll('button').filter((b) => b.text() === 'Corrigir')).toHaveLength(1)
  })

  it('sem permissão não há botão "Corrigir"', async () => {
    await abrir(false)
    expect(w!.findAll('button').some((b) => b.text() === 'Corrigir')).toBe(false)
  })

  it('corrige a versão vigente: POST em /vaccinations/{id}/corrections com o motivo', async () => {
    const chamadas = await abrir(true)
    await w!.findAll('button').find((b) => b.text() === 'Corrigir')!.trigger('click')
    await flushPromises()
    await escreverMotivo('lote digitado errado de novo')
    salvar().click()
    await flushPromises()
    const post = chamadas.find((c) => c.metodo === 'POST')!
    expect(post.caminho).toBe('/web/v1/vaccinations/vc1/corrections')
    expect(post.corpo).toMatchObject({ animalId: 'a1', lotNumber: 'L123', correctionReason: 'lote digitado errado de novo' })
  })
})

// ---------------------------------------------------------------- versões

describe('agruparVersoes e avaliacaoMaisRecente', () => {
  it('coloca a original sob a correção e deixa fora a versão substituída', () => {
    const original = avaliacao('a1', '2026-09-01T10:00:00Z')
    const corrigida = avaliacao('a2', '2026-09-02T10:00:00Z', { previousVersionId: 'a1', corrected: true, correctionReason: 'nota errada' })
    const outra = avaliacao('a3', '2026-08-01T10:00:00Z')
    const grupos = agruparVersoes([corrigida, original, outra])
    expect(grupos.map((g) => g.vigente.id)).toEqual(['a2', 'a3'])
    expect(grupos[0].originais.map((o) => o.id)).toEqual(['a1'])
  })

  it('escolhe a mais recente sem depender da ordem da lista', () => {
    const lista = [avaliacao('a3', '2026-08-01T10:00:00Z'), avaliacao('a4', '2026-10-05T10:00:00Z'), avaliacao('a5', '2026-09-01T10:00:00Z')]
    expect(avaliacaoMaisRecente(lista)?.id).toBe('a4')
    expect(avaliacaoMaisRecente([])).toBeNull()
  })
})

// ---------------------------------------------------------------- página /avaliacoes-ambientais

describe('rota /avaliacoes-ambientais', () => {
  const rota = (nome: string) => criarRouter(createMemoryHistory()).getRoutes().find((r) => r.name === nome)!
  const entrada = (nome: string, perfil: 'ADMIN' | 'VET' | 'OBSERVER' | 'TUTOR') => ({ nome, fullPath: '/', params: {}, meta: rota(nome).meta, autenticado: true, perfil })

  it('Admin, Veterinário e Observador abrem; Tutor vai para "sem permissão"', () => {
    for (const p of ['ADMIN', 'VET', 'OBSERVER'] as const) expect(decidirNavegacao(entrada('avaliacoesAmbientais', p))).toBe(true)
    expect(decidirNavegacao(entrada('avaliacoesAmbientais', 'TUTOR'))).toEqual({ name: 'semPermissao' })
  })

  it('a tela da avaliação também abre para o Observador (somente leitura)', () => {
    expect(decidirNavegacao(entrada('avaliacaoAmbiental', 'OBSERVER'))).toBe(true)
    expect(decidirNavegacao(entrada('avaliacaoAmbiental', 'TUTOR'))).toEqual({ name: 'semPermissao' })
  })
})

describe('AvaliacoesAmbientaisView', () => {
  const enderecos = [
    { id: 'e2', companyId: 'c1', name: 'Haras Lua', status: 'ACTIVE' },
    { id: 'e1', companyId: 'c1', name: 'Fazenda Sol', status: 'ACTIVE' },
    { id: 'e3', companyId: 'c1', name: 'Sítio Velho', status: 'INACTIVE' },
  ]

  function api(extra: (caminho: string, addressId: string | null) => unknown = () => undefined) {
    return simularApi((c) => {
      const r = extra(c.caminho, c.url.searchParams.get('addressId'))
      if (r !== undefined) return r
      if (c.caminho.endsWith('/companies')) return pagina([{ id: 'c1', legalName: 'Agropecuária Sol Ltda', tradeName: 'Sol' }])
      if (c.caminho.endsWith('/addresses')) return pagina(enderecos)
      if (c.caminho.endsWith('/environment-assessments') && c.url.searchParams.get('addressId') === 'e1') {
        return pagina([avaliacao('a1', '2026-09-01T10:00:00Z', { index: { score: 90, band: 'GOOD' } }), avaliacao('a2', '2026-09-20T10:00:00Z', { index: { score: 61, band: 'REGULAR' } })])
      }
      if (c.caminho.endsWith('/environment-assessments')) return pagina([])
      return undefined
    })
  }

  async function abrir(perfil: 'ADMIN' | 'VET' | 'OBSERVER') {
    entrarComo(perfil)
    const router = criarRouter(createMemoryHistory())
    await router.push('/avaliacoes-ambientais')
    await router.isReady()
    w = mount(AvaliacoesAmbientaisView, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
  }

  it('lista os endereços ativos com a avaliação mais recente e o índice, e liga à tela do endereço', async () => {
    api()
    await abrir('OBSERVER')
    const texto = w!.text()
    expect(texto).toContain('Fazenda Sol')
    expect(texto).toContain('Haras Lua')
    expect(texto).not.toContain('Sítio Velho')
    expect(texto).toContain('Sol')
    expect(texto).toContain('61/100 (Regular)')
    expect(texto).toContain('Sem avaliação registrada')
    const links = w!.findAll('a').map((a) => a.attributes('href'))
    expect(links).toContain('/cadastros/empresas/c1/enderecos/e1/avaliacao')
    expect(w!.findAll('button').some((b) => /Registrar|Corrigir|Nova/.test(b.text()))).toBe(false)
  })

  it('falha na consulta de um endereço só afeta a própria linha e permite tentar de novo', async () => {
    let falhar = true
    api((caminho, addressId) => (caminho.endsWith('/environment-assessments') && addressId === 'e2' && falhar ? new Response(JSON.stringify({ type: 'urn:petlives:problem:x', title: 'Erro', status: 500 }), { status: 500, headers: { 'Content-Type': 'application/problem+json' } }) : undefined))
    await abrir('VET')
    expect(w!.text()).toContain('Não foi possível consultar')
    expect(w!.text()).toContain('61/100 (Regular)')
    falhar = false
    await w!.findAll('button').find((b) => b.text() === 'Tentar de novo')!.trigger('click')
    await flushPromises()
    expect(w!.text()).not.toContain('Não foi possível consultar')
  })
})

describe('AvaliacaoAmbientalView: perfis', () => {
  async function abrir(perfil: 'ADMIN' | 'VET' | 'OBSERVER') {
    simularApi((c) => {
      if (c.caminho.endsWith('/catalogs')) return { environmentChecklistItems: [] }
      if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c1', name: 'Fazenda Sol', status: 'ACTIVE', type: 'FARM', city: 'Tubarão', state: 'SC', country: 'BR' }])
      if (c.caminho.endsWith('/environment-assessments')) return pagina([avaliacao('a1', '2026-09-20T10:00:00Z')])
      return undefined
    })
    entrarComo(perfil)
    const router = criarRouter(createMemoryHistory())
    await router.push('/cadastros/empresas/c1/enderecos/e1/avaliacao')
    await router.isReady()
    w = mount(AvaliacaoAmbientalView, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
  }

  it('Observador só consulta: sem registrar nem corrigir, e a migalha volta para as avaliações do escopo', async () => {
    await abrir('OBSERVER')
    const botoes = w!.findAll('button').map((b) => b.text())
    expect(botoes.some((t) => /Nova avaliação|Registrar|Corrigir/.test(t))).toBe(false)
    expect(w!.findAll('a').some((a) => a.attributes('href') === '/avaliacoes-ambientais')).toBe(true)
  })

  it('Veterinário vê "Corrigir" e a migalha das avaliações; Admin volta para Empresas e endereços', async () => {
    await abrir('VET')
    expect(w!.findAll('button').some((b) => b.text() === 'Corrigir')).toBe(true)
    expect(w!.findAll('a').some((a) => a.attributes('href') === '/avaliacoes-ambientais')).toBe(true)
    w!.unmount()
    await abrir('ADMIN')
    expect(w!.findAll('a').some((a) => a.attributes('href') === '/cadastros/empresas')).toBe(true)
    expect(w!.findAll('a').some((a) => a.attributes('href') === '/avaliacoes-ambientais')).toBe(false)
  })
})

describe('AvaliacaoAmbientalView: correção R6 ponta a ponta', () => {
  const item = { id: 'i1', code: 'C1', groupLabel: 'Abrigo', label: 'Cobertura', critical: false, displayOrder: 1 }
  const vigente = avaliacao('as1', '2026-09-20T10:00:00Z', { items: [{ checklistItem: item, rating: 'ADEQUATE', note: null }] })

  it('"Salvar correção" só habilita com motivo válido e o POST leva os itens do checklist e o correctionReason', async () => {
    const { chamadas } = simularApi((c) => {
      if (c.metodo === 'POST') return { ...vigente, id: 'as2', previousVersionId: 'as1', corrected: true }
      if (c.caminho.endsWith('/catalogs')) return { environmentChecklistItems: [item] }
      if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c1', name: 'Fazenda Sol', status: 'ACTIVE', type: 'FARM', city: 'Tubarão', state: 'SC', country: 'BR' }])
      if (c.caminho.endsWith('/environment-assessments')) return pagina([vigente])
      return undefined
    })
    entrarComo('VET')
    const router = criarRouter(createMemoryHistory())
    await router.push('/cadastros/empresas/c1/enderecos/e1/avaliacao')
    await router.isReady()
    w = mount(AvaliacaoAmbientalView, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()

    await w.findAll('button').find((b) => b.text() === 'Corrigir')!.trigger('click')
    await flushPromises()
    expect(desabilitado()).toBe(true)
    await escreverMotivo('abcd')
    expect(desabilitado()).toBe(true)
    await escreverMotivo('nota lançada no item errado')
    expect(desabilitado()).toBe(false)
    salvar().click()
    await flushPromises()

    const post = chamadas.find((c) => c.metodo === 'POST')!
    expect(post.caminho).toBe('/web/v1/environment-assessments/as1/corrections')
    expect(post.corpo).toMatchObject({ addressId: 'e1', eventAt: '2026-09-20T10:00:00Z', items: [{ checklistItemId: 'i1', rating: 'ADEQUATE' }], correctionReason: 'nota lançada no item errado' })
  })
})

describe('MeuAnimalView: R5 do Tutor só nas próprias marcações', () => {
  const ocorrenciaDe = (planItemId: string, sourceDevice: 'TUTOR_PORTAL' | 'WEB_PORTAL'): FeedingOccurrence => ({
    ...ocorrencia,
    planItemId,
    food: { id: planItemId, name: sourceDevice === 'TUTOR_PORTAL' ? 'Ração do tutor' : 'Ração da clínica' },
    execution: { ...ocorrencia.execution!, id: `x-${planItemId}`, planItemId, authorship: { ...autoria, sourceDevice } },
  })

  it('mostra "Corrigir" só na marcação do portal do tutor e posta em /feeding-executions/{id}/corrections', async () => {
    const { chamadas } = simularApi((c) => {
      if (c.metodo === 'POST') return { ...ocorrencia.execution, id: 'x-novo' }
      if (c.caminho.endsWith('/animals/a1')) return { id: 'a1', name: 'Thor', species: { id: 's1', code: 'DOG', name: 'Cão' }, breed: null, breedKind: 'UNDEFINED', sex: 'MALE', birthDate: null, birthDateEstimated: false, ageMonths: 30, address: { id: 'e1', name: 'Casa', companyId: 'c1' }, status: 'ACTIVE', validated: true, version: 1, coat: { color: null, pattern: null, hairType: null, markingsDescription: null }, identifiers: [] }
      if (c.caminho.endsWith('/feeding-plans')) return pagina([{ id: 'pl1', animal: animalRef(), status: 'ACTIVE', currentVersion: { id: 'pv1', versionNumber: 1, validFrom: '2026-09-01', validTo: null, effectiveValidTo: null, goal: 'Manutenção', instructions: null, items: [] } }])
      if (c.caminho.endsWith('/feeding-plans/pl1/occurrences')) return pagina([ocorrenciaDe('p1', 'TUTOR_PORTAL'), ocorrenciaDe('p2', 'WEB_PORTAL')])
      return undefined
    })
    entrarComo('TUTOR')
    const router = criarRouter(createMemoryHistory())
    await router.push('/meus-animais/a1?aba=alimentacao')
    await router.isReady()
    const { default: MeuAnimalView } = await import('@/views/tutor/MeuAnimalView.vue')
    w = mount(MeuAnimalView, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()

    expect(w.findAll('button').filter((b) => b.text() === 'Corrigir')).toHaveLength(1)
    expect(w.text()).toContain('Registrada pela clínica.')
    await w.findAll('button').find((b) => b.text() === 'Corrigir')!.trigger('click')
    await flushPromises()
    await escreverMotivo('marquei a refeição errada')
    salvar().click()
    await flushPromises()
    const post = chamadas.find((c) => c.metodo === 'POST')!
    expect(post.caminho).toBe('/web/v1/feeding-executions/x-p1/corrections')
    expect(post.corpo).toMatchObject({ planItemId: 'p1', correctionReason: 'marquei a refeição errada' })
  })
})
