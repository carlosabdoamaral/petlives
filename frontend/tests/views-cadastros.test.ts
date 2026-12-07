import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { createMemoryHistory } from 'vue-router'
import App from '@/App.vue'
import HistoricoVersoes from '@/components/cadastros/HistoricoVersoes.vue'
import { criarRouter } from '@/router'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { ItemCatalogo } from '@/types/admin'
import type { TokenResponse, UserMe } from '@/types/usuario'
import { montarHistoricoVersoes } from '@/utils/versoesCatalogo'

const json = (c: unknown, status = 200): Response => new Response(JSON.stringify(c), { status, headers: { 'Content-Type': 'application/json' } })
const pagina = <T>(items: T[]) => ({ items, nextCursor: null, totalCount: items.length })

const usuario = (perfil: UserMe['profile']): UserMe => ({
  id: 'u1',
  name: 'Maria Teste',
  email: 'maria@x.com',
  profile: perfil,
  tutorId: perfil === 'TUTOR' ? 't1' : null,
  companies: [],
  addresses: [],
  effectiveScope: { global: perfil === 'ADMIN', companyIds: [], addressIds: [] },
  counters: { openSyncConflicts: 0 },
  displaySubtitle: 'Teste',
})
const tokens = (perfil: UserMe['profile']): TokenResponse => ({
  accessToken: 'a1',
  accessTokenExpiresAt: new Date(Date.now() + 3_600_000).toISOString(),
  refreshToken: 'r1',
  refreshTokenExpiresAt: new Date(Date.now() + 86_400_000).toISOString(),
  user: usuario(perfil),
})

type Registro = { url: string; metodo: string; corpo: unknown }
type Resposta = (url: string, metodo: string) => unknown | undefined

let app: VueWrapper | null = null
let registro: Registro[] = []

beforeEach(() => {
  localStorage.clear()
  LayoutStore.instancia.limpar()
  registro = []
})
afterEach(() => {
  app?.unmount()
  app = null
  document.body.innerHTML = ''
  vi.unstubAllGlobals()
})

/** Abre a aplicação logada no perfil, com `rotas` respondendo as chamadas da tela (o resto devolve página vazia). */
async function abrir(perfil: UserMe['profile'], caminho: string, rotas: Resposta = () => undefined) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
      const u = String(url)
      const metodo = init?.method ?? 'GET'
      if (u.includes('/auth/login')) return json(tokens(perfil))
      registro.push({ url: u, metodo, corpo: init?.body ? JSON.parse(String(init.body)) : undefined })
      const r = rotas(u, metodo)
      return json(r === undefined ? pagina([]) : r)
    }),
  )
  const sessao = SessaoStore.recriar()
  await sessao.entrar('x@y.com', 'senha-longa-123')
  const router = criarRouter(createMemoryHistory())
  await router.push(caminho)
  await router.isReady()
  app = mount(App, { global: { plugins: [router] }, attachTo: document.body })
  await flushPromises()
  return { router, sessao }
}

const botao = (texto: string): HTMLElement | undefined => Array.from(document.body.querySelectorAll<HTMLElement>('button, a')).find((b) => b.textContent?.trim() === texto)
const escrever = async (el: HTMLInputElement | HTMLTextAreaElement, valor: string): Promise<void> => {
  el.value = valor
  el.dispatchEvent(new Event('input', { bubbles: true }))
  await flushPromises()
}
const escolher = async (el: HTMLSelectElement, valor: string): Promise<void> => {
  el.value = valor
  el.dispatchEvent(new Event('change', { bubbles: true }))
  await flushPromises()
}

describe('formulário de usuário: cardinalidade dos vínculos', () => {
  it('não envia o cadastro de um veterinário sem empresa e mostra o motivo', async () => {
    await abrir('ADMIN', '/cadastros/usuarios/novo')
    const campos = document.body.querySelectorAll<HTMLInputElement>('main input[type="text"], main input:not([type])')
    await escrever(campos[0], 'Dra. Ana')
    await escrever(campos[1], 'ana@clinica.com')
    botao('Criar usuário e enviar convite')!.click()
    await flushPromises()
    expect(registro.some((r) => r.metodo === 'POST' && r.url.endsWith('/admin/v1/users'))).toBe(false)
    expect(document.body.textContent).toContain('Veterinário precisa de pelo menos uma empresa.')
  })
})

describe('catálogos versionados: exibição das versões', () => {
  const v1: ItemCatalogo = { id: 'r1', code: 'TEMP-CAO', active: false, version: 2, ruleVersion: 1, retiredAt: '2026-03-10T12:00:00Z', validated: true, max: 39.2, name: 'Faixa de temperatura do cão' }
  const v2: ItemCatalogo = { id: 'r2', code: 'TEMP-CAO', active: true, version: 1, ruleVersion: 2, validated: false, max: 39.5, name: 'Faixa de temperatura do cão' }

  it('histórico: número da versão, "Em uso", "Retirada" com data e selo de pendente de validação', () => {
    const w = mount(HistoricoVersoes, { props: { versoes: montarHistoricoVersoes([v1, v2]), campos: [{ chave: 'max', rotulo: 'Máximo' }] } })
    const itens = w.findAll('li.versao')
    expect(itens).toHaveLength(2)
    expect(itens[0].text()).toContain('v2')
    expect(itens[0].text()).toContain('Em uso')
    expect(itens[0].text()).toContain('Pendente de validação veterinária')
    expect(itens[0].text()).toContain('Máximo: 39,2 → 39,5')
    expect(itens[1].text()).toContain('v1')
    expect(itens[1].text()).toContain('Retirada em 10/03/2026')
    expect(itens[1].text()).not.toContain('Pendente de validação veterinária')
  })

  it('lista de faixas de referência: ADMIN vê a versão em uso e o selo de pendente', async () => {
    await abrir('ADMIN', '/cadastros/catalogos/faixas-referencia', (url) => {
      if (url.includes('/admin/v1/catalogs/reference-ranges')) return pagina([v2])
      if (url.endsWith('/web/v1/catalogs')) return { species: [] }
      return undefined
    })
    const texto = document.body.textContent ?? ''
    expect(texto).toContain('v2')
    expect(texto).toContain('Pendente de validação veterinária')
    expect(texto).toContain('Marcar como validado')
  })
})

describe('privacidade: anonimizar tutor', () => {
  const tutor = { id: 't9', companyId: 'c1', name: 'Joana Prado', phone: null, email: 'joana@x.com', animalCount: 2, anonymized: false, version: 1 }

  it('só chama a API depois que o nome do tutor é digitado e o motivo escolhido', async () => {
    await abrir('ADMIN', '/privacidade', (url, metodo) => {
      if (url.includes('/web/v1/tutors') && metodo === 'GET') return pagina([tutor])
      if (url.includes('/anonymize')) return { tutorId: 't9', anonymizedAt: '2026-10-01T10:00:00Z', userDeactivated: true }
      if (url.includes('/admin/v1/data-export-runs')) return pagina([])
      return undefined
    })
    await escrever(document.body.querySelector<HTMLInputElement>('#priv-busca')!, 'joana')
    botao('Buscar')!.click()
    await flushPromises()
    document.body.querySelector<HTMLElement>('button.tutor')!.click()
    await flushPromises()
    botao('Anonimizar tutor')!.click()
    await flushPromises()
    expect(document.body.textContent).toContain('Não é possível desfazer')
    botao('Continuar')!.click()
    await flushPromises()

    const confirmar = (): HTMLElement => Array.from(document.body.querySelectorAll<HTMLElement>('[role="dialog"] button')).find((b) => b.textContent?.trim() === 'Anonimizar tutor')!
    const chamadas = (): Registro[] => registro.filter((r) => r.url.includes('/anonymize'))
    expect(confirmar().getAttribute('aria-disabled')).toBe('true')
    confirmar().click()
    await flushPromises()
    expect(chamadas()).toHaveLength(0)

    await escrever(document.body.querySelector<HTMLInputElement>('#anon-nome')!, 'Joana')
    await escolher(document.body.querySelector<HTMLSelectElement>('#anon-motivo')!, 'TITULAR')
    expect(confirmar().getAttribute('aria-disabled')).toBe('true')
    confirmar().click()
    await flushPromises()
    expect(chamadas()).toHaveLength(0)

    await escrever(document.body.querySelector<HTMLInputElement>('#anon-nome')!, 'joana prado')
    expect(confirmar().getAttribute('aria-disabled')).toBeNull()
    confirmar().click()
    await flushPromises()
    expect(chamadas()).toHaveLength(1)
    expect(chamadas()[0].metodo).toBe('POST')
    expect(chamadas()[0].url).toContain('/admin/v1/tutors/t9/anonymize')
    expect(chamadas()[0].corpo).toEqual({ confirmation: 'ANONIMIZAR', reason: 'Pedido do titular' })
  })
})

describe('relatórios: exportação CSV', () => {
  it('Observador não vê "Exportar CSV" e lê o aviso de dados de tutores', async () => {
    await abrir('OBSERVER', '/relatorios')
    expect(botao('Exportar CSV')).toBeUndefined()
    expect(document.body.textContent).toContain('Dados de tutores não são incluídos no seu perfil.')
    expect(botao('Gerar relatório')).toBeDefined()
  })

  it('Veterinário e Administrador veem "Exportar CSV"', async () => {
    await abrir('VET', '/relatorios')
    expect(botao('Exportar CSV')).toBeDefined()
    expect(document.body.textContent).not.toContain('Dados de tutores não são incluídos no seu perfil.')
  })
})

describe('auditoria e área do tutor', () => {
  it('auditoria: ADMIN lista os registros mais recentes primeiro com ação em pt-BR', async () => {
    await abrir('ADMIN', '/auditoria', (url) => {
      if (url.includes('/audit-log')) {
        return pagina([{ id: 1, occurredAt: '2026-10-01T13:00:00Z', actor: { id: 'u1', name: 'Maria Teste', profile: 'ADMIN' }, sourceDevice: 'WEB_PORTAL', correlationId: null, action: 'EXPORT', entity: 'tutor', entityId: null, addressId: null, changes: null, metadata: null }])
      }
      return undefined
    })
    expect(registro.some((r) => r.url.includes('/audit-log') && r.url.includes('sort=-occurredAt'))).toBe(true)
    expect(document.body.textContent).toContain('Exportação')
    expect(document.body.textContent).toContain('Maria Teste')
  })

  it('tutor sem animais vê a orientação para falar com a clínica', async () => {
    await abrir('TUTOR', '/meus-animais')
    expect(document.body.textContent).toContain('Você ainda não tem animais vinculados.')
  })
})
