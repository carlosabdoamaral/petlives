import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import AnimaisView from '@/views/animais/AnimaisView.vue'
import AnimalFormView from '@/views/animais/AnimalFormView.vue'
import { SessaoStore } from '@/stores/SessaoStore'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { descreverConflitos, camposApi, formVazio } from '@/utils/animalForm'
import type { UserMe } from '@/types/usuario'

const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })
const problema = (status: number, slug: string, extra: Record<string, unknown> = {}): Response =>
  new Response(JSON.stringify({ type: `urn:petlives:problem:${slug}`, title: 'Erro', status, ...extra }), { status, headers: { 'Content-Type': 'application/problem+json' } })
const pagina = (items: unknown[], nextCursor: string | null = null, totalCount = items.length) => ({ items, nextCursor, totalCount })

function usuario(perfil: UserMe['profile']): UserMe {
  return { id: 'u1', name: 'Fulano', email: 'f@x.br', profile: perfil, tutorId: null, companies: [], addresses: [], effectiveScope: { global: false, companyIds: [], addressIds: [] }, counters: { openSyncConflicts: 0 }, displaySubtitle: '' }
}

const resumo = (id: string, nome: string, extra: Record<string, unknown> = {}) => ({
  id, name: nome, species: { id: 'sp-cao', code: 'DOG', name: 'Cão' }, breed: { id: 'b1', name: 'Golden retriever' }, breedKind: 'DEFINED', sex: 'MALE', birthDate: '2022-03-14', birthDateEstimated: false,
  ageMonths: 54, address: { id: 'e1', name: 'Clínica-escola', companyId: 'c1' }, tutor: null, tutorRedacted: false, status: 'ACTIVE', activeAlerts: { critical: 0, warning: 0, info: 0 }, validated: true, ...extra,
})

const catalogos = {
  version: 1,
  species: [{ id: 'sp-cao', code: 'DOG', name: 'Cão', namePlural: 'Cães', bcsScaleCode: 'DOG_1_9', neonateMaxDays: 14, youngMaxDays: 365, displayOrder: 1 }],
  breeds: [{ id: 'b1', code: 'GOLDEN', speciesId: 'sp-cao', name: 'Golden retriever', brachycephalic: false, adultWeightMinKg: 29, adultWeightMaxKg: 34 }],
  coatColors: [{ id: 'cor1', code: 'GOLDEN', speciesId: 'sp-cao', name: 'Dourada' }],
  vaccines: [], foods: [], bcsScales: [], hydrationReferences: [], anamnesisTemplates: [], dismissReasons: [],
}

const detalhe = {
  ...resumo('a1', 'Thor', { tutor: { id: 't1', name: 'Rafael', phone: null, email: null } }),
  version: 3, coat: { color: { code: 'GOLDEN', label: 'Dourada' }, pattern: null, hairType: null, markingsDescription: null }, identifiers: [], breedOrigins: [], mother: null, father: null,
  motherExternal: null, fatherExternal: null, reproductiveStatus: null, completeness: { percent: 90, missing: [] }, validatedBy: null, validatedAt: null, openConflicts: [], createdAt: '', updatedAt: '',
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

async function montar(componente: typeof AnimaisView | typeof AnimalFormView, rota: string, caminho: string, perfil: UserMe['profile'] = 'VET') {
  const store = SessaoStore.recriar()
  await store.pronta
  store.estado.usuario = usuario(perfil)
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: caminho, component: componente }, { path: '/:x(.*)*', component: { template: '<div />' } }] })
  await router.push(rota)
  await router.isReady()
  w = mount(componente, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return router
}

const campo = (rotulo: string): HTMLInputElement | HTMLSelectElement | HTMLTextAreaElement => {
  const l = Array.from(document.body.querySelectorAll('label')).find((x) => x.textContent?.trim().startsWith(rotulo))
  if (!l) throw new Error(`campo "${rotulo}" não encontrado`)
  return document.getElementById(l.getAttribute('for') as string) as HTMLInputElement
}
async function digitar(rotulo: string, valor: string) {
  const el = campo(rotulo)
  el.value = valor
  el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true }))
  await flushPromises()
}
const botao = (texto: string) => Array.from(document.body.querySelectorAll('button, a')).find((b) => b.textContent?.trim().includes(texto)) as HTMLElement | undefined

describe('AnimaisView', () => {
  function api() {
    const f = vi.fn(async (url: unknown) => {
      const u = String(url)
      if (u.includes('/web/v1/animals')) {
        const cursor = new URL(u, 'http://x').searchParams.get('cursor')
        return cursor ? json(pagina([resumo('a3', 'Estrela')], null, 3)) : json(pagina([resumo('a1', 'Thor', { activeAlerts: { critical: 2, warning: 0, info: 0 } }), resumo('a2', 'Luna')], 'c2', 3))
      }
      if (u.includes('/catalogs')) return json(catalogos)
      if (u.includes('/addresses')) return json(pagina([{ id: 'e1', name: 'Clínica-escola', companyId: 'c1' }]))
      return json(pagina([]))
    })
    vi.stubGlobal('fetch', f)
    return f
  }

  it('lista com selo de alerta em texto, link para a ficha e "Carregar mais" com contagem', async () => {
    const f = api()
    await montar(AnimaisView, '/animais', '/animais')
    expect(w!.text()).toContain('Thor')
    expect(w!.text()).toContain('2 críticos')
    expect(w!.text()).toContain('Sem alertas')
    expect(w!.find('a[href="/animais/a1"]').exists()).toBe(true)
    expect(w!.text()).toContain('Cadastrar animal')
    const mais = w!.findAll('button').find((b) => b.text().includes('Carregar mais'))!
    expect(mais.text()).toContain('(1)')
    await mais.trigger('click')
    await flushPromises()
    expect(w!.text()).toContain('Estrela')
    expect(f.mock.calls.some(([u]) => String(u).includes('cursor=c2'))).toBe(true)
  })

  it('Observador não tem "Cadastrar animal" e a busca não promete tutor', async () => {
    api()
    await montar(AnimaisView, '/animais', '/animais', 'OBSERVER')
    expect(w!.text()).not.toContain('Cadastrar animal')
    expect(w!.html()).toContain('Nome ou identificação')
    expect(w!.html()).not.toContain('Nome, identificação ou tutor')
  })

  it('o filtro de espécie recarrega do início com speciesId', async () => {
    const f = api()
    await montar(AnimaisView, '/animais', '/animais')
    const sel = campo('Espécie') as HTMLSelectElement
    sel.value = 'sp-cao'
    sel.dispatchEvent(new Event('change', { bubbles: true }))
    await flushPromises()
    const ultima = f.mock.calls.filter(([u]) => /\/web\/v1\/animals\?/.test(String(u))).pop()!
    expect(String(ultima[0])).toContain('speciesId=sp-cao')
    expect(String(ultima[0])).not.toContain('cursor=')
  })
})

describe('AnimalFormView', () => {
  it('edição: 409 field-conflict mostra os campos que mudaram e permite recarregar (ADR-009)', async () => {
    let versaoServidor = 3
    const f = vi.fn(async (url: unknown, init?: RequestInit) => {
      const u = String(url)
      const metodo = init?.method ?? 'GET'
      if (u.endsWith('/animals/a1') && metodo === 'GET') return json({ ...detalhe, version: versaoServidor, name: versaoServidor === 3 ? 'Thor' : 'Thor Junior' })
      if (u.endsWith('/animals/a1') && metodo === 'PATCH') {
        versaoServidor = 4
        return problema(409, 'field-conflict', { errors: [{ field: 'name', code: 'FIELD_CONFLICT', message: 'Alterado por outra pessoa.', rejectedValue: 'Thor Junior' }] })
      }
      if (u.includes('/catalogs')) return json(catalogos)
      if (u.includes('/companies')) return json(pagina([{ id: 'c1', legalName: 'Unisul', tradeName: null }]))
      if (u.includes('/addresses')) return json(pagina([{ id: 'e1', name: 'Clínica-escola', companyId: 'c1' }]))
      return json(pagina([]))
    })
    vi.stubGlobal('fetch', f)
    await montar(AnimalFormView, '/animais/a1/editar', '/animais/:id/editar')
    expect((campo('Nome') as HTMLInputElement).value).toBe('Thor')

    await digitar('Nome', 'Thor Meu')
    botao('Salvar animal')!.click()
    await flushPromises()

    const patch = f.mock.calls.find(([, i]) => (i as RequestInit | undefined)?.method === 'PATCH')!
    expect(JSON.parse(String((patch[1] as RequestInit).body))).toEqual({ name: 'Thor Meu', baseVersion: 3 })
    expect(document.body.textContent).toContain('alterado por outra pessoa')
    expect(document.body.textContent).toContain('Nome:')
    expect(document.body.textContent).toContain('Thor Junior')
    expect(document.body.textContent).toContain('Thor Meu')

    botao('Recarregar dados atuais')!.click()
    await flushPromises()
    expect((campo('Nome') as HTMLInputElement).value).toBe('Thor Junior')
    expect(document.body.textContent).not.toContain('alterado por outra pessoa')
  })

  it('cadastro: microchip com menos de 15 dígitos é recusado antes de enviar; duplicidade da API aparece na linha', async () => {
    let posts = 0
    const f = vi.fn(async (url: unknown, init?: RequestInit) => {
      const u = String(url)
      if (u.endsWith('/web/v1/animals') && init?.method === 'POST') {
        posts++
        return problema(409, 'identifier-already-used', { errors: [{ field: 'identifiers[0].value', code: 'UNIQUE', message: 'Este microchip já está no animal Luna.' }] })
      }
      if (u.includes('/catalogs')) return json(catalogos)
      if (u.includes('/companies')) return json(pagina([{ id: 'c1', legalName: 'Unisul', tradeName: null }]))
      if (u.includes('/addresses')) return json(pagina([{ id: 'e1', name: 'Clínica-escola', companyId: 'c1' }]))
      return json(pagina([]))
    })
    vi.stubGlobal('fetch', f)
    await montar(AnimalFormView, '/animais/novo', '/animais/novo')

    await digitar('Nome', 'Bolt')
    await digitar('Espécie', 'sp-cao')
    botao('SRD')!.click()
    await flushPromises()
    await digitar('Número 1', '123')
    botao('Salvar animal')!.click()
    await flushPromises()
    expect(posts).toBe(0)
    expect(document.body.textContent).toContain('Informe 15 dígitos, só números.')

    await digitar('Número 1', '985112004771233')
    botao('Salvar animal')!.click()
    await flushPromises()
    expect(posts).toBe(1)
    expect(document.body.textContent).toContain('Este microchip já está no animal Luna.')
    expect(document.body.textContent).toContain('Corrija 1 campo para salvar.')
  })

  it('Tutor cria com campos limitados: sem busca de tutor e sem genitores', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async (url: unknown) => {
        const u = String(url)
        if (u.includes('/catalogs')) return json(catalogos)
        if (u.includes('/companies')) return json(pagina([]))
        return json(pagina([]))
      }),
    )
    await montar(AnimalFormView, '/animais/novo', '/animais/novo', 'TUTOR')
    expect(document.body.textContent).not.toContain('Genitores')
    expect(document.body.textContent).toContain('Você será registrado como tutor')
    expect(Array.from(document.body.querySelectorAll('label')).some((l) => l.textContent?.startsWith('Tutor'))).toBe(false)
  })
})

describe('conflito de edição (função pura)', () => {
  it('traduz o 409 em "campo, valor atual e o seu"; ids ficam sem valor cru', () => {
    const meus = camposApi({ ...formVazio(), name: 'Thor Meu', addressId: 'e1', tutorId: 't9' })
    const c = descreverConflitos(
      [
        { field: 'name', code: 'FIELD_CONFLICT', message: 'x', rejectedValue: 'Thor Junior' },
        { field: 'tutorId', code: 'FIELD_CONFLICT', message: 'x', rejectedValue: 't1' },
      ],
      meus,
    )
    expect(c[0]).toEqual({ campo: 'name', rotulo: 'Nome', valorServidor: 'Thor Junior', seuValor: 'Thor Meu' })
    expect(c[1]).toMatchObject({ campo: 'tutorId', rotulo: 'Tutor', valorServidor: null, seuValor: null })
  })
})
