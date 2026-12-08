/** Apoio dos testes do portal: fetch simulado, fixtures de DTO e roteador mínimo. */
import { vi } from 'vitest'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AlertDto } from '@/types/alertaDto'
import type { Perfil } from '@/types/api'
import type { DashboardTodayResponse } from '@/types/painel'
import type { UserMe } from '@/types/usuario'

export interface Chamada {
  url: URL
  caminho: string
  metodo: string
  corpo: unknown
}

type Resposta = unknown | Response | undefined

/** Substitui `fetch`. O manipulador devolve objeto (200 JSON), `Response` ou `undefined` (404). Devolve as chamadas feitas. */
export function simularApi(manipulador: (c: Chamada) => Resposta | Promise<Resposta>): { chamadas: Chamada[] } {
  const chamadas: Chamada[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (entrada: RequestInfo | URL, init?: RequestInit) => {
      const url = new URL(String(entrada), 'http://localhost')
      const chamada: Chamada = {
        url,
        caminho: url.pathname.replace(/^\/api/, ''),
        metodo: init?.method ?? 'GET',
        corpo: typeof init?.body === 'string' ? JSON.parse(init.body) : undefined,
      }
      chamadas.push(chamada)
      const r = await manipulador(chamada)
      if (r instanceof Response) return r
      if (r === undefined) return problema(404, 'not-found')
      return new Response(JSON.stringify(r), { status: 200, headers: { 'Content-Type': 'application/json' } })
    }),
  )
  return { chamadas }
}

export function problema(status: number, slug: string, extra: Record<string, unknown> = {}): Response {
  return new Response(JSON.stringify({ type: `urn:petlives:problem:${slug}`, title: 'Falha', status, detail: `Detalhe ${slug}`, ...extra }), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  })
}

export const pagina = <T>(items: T[], nextCursor: string | null = null, totalCount = items.length) => ({ items, nextCursor, totalCount })

export const animalRef = (id = 'a1', name = 'Thor', speciesName = 'Cão') => ({ id, name, speciesCode: 'DOG', speciesName })
export const enderecoRef = { id: 'e1', name: 'Fazenda Sol', companyId: 'c1' }
export const autor = (name = 'Dra. Helena Bortolini', profile: Perfil = 'VET') => ({ id: 'u1', name, profile })

export function alerta(p: Partial<AlertDto> = {}): AlertDto {
  return {
    id: 'al1',
    ruleCode: 'TEMP-CAN-01',
    ruleVersion: 1,
    ruleDescription: 'cães: acima de 39,2 °C',
    ruleValidated: true,
    type: 'RANGE',
    severity: 'WARNING',
    state: 'OPEN',
    animal: animalRef(),
    address: enderecoRef,
    environmentAssessmentId: null,
    encounterId: 'enc1',
    downgraded: false,
    summary: 'temperatura 39,8 °C',
    measurementId: 'm1',
    measurementType: 'TEMPERATURE',
    observedValue: 39.8,
    unit: 'degC',
    context: {},
    triggeredAt: '2026-09-30T11:52:00Z',
    acknowledged: null,
    resolved: null,
    dismissed: null,
    version: 1,
    ...p,
  }
}

export function painel(p: Partial<DashboardTodayResponse> = {}): DashboardTodayResponse {
  return {
    date: '2026-09-30',
    lastSyncAt: '2026-09-30T12:14:00Z',
    animals: {
      activeTotal: 248,
      bySpecies: [
        { speciesId: 's2', speciesCode: 'CAT', namePlural: 'Gatos', count: 54 },
        { speciesId: 's1', speciesCode: 'DOG', namePlural: 'Cães', count: 131 },
        { speciesId: 's3', speciesCode: 'HORSE', namePlural: 'Equinos', count: 22 },
        { speciesId: 's4', speciesCode: 'RABBIT', namePlural: 'Coelhos', count: 3 },
      ],
    },
    encounters: { week: 37, today: 12 },
    alerts: { activeTotal: 12, critical: 2, warning: 6, info: 4 },
    syncConflicts: { open: 3 },
    sanitaryAgenda: [
      { animal: animalRef('a2', 'Estrela', 'Égua'), address: enderecoRef, vaccine: { id: 'v1', name: 'Influenza equina' }, doseLabel: 'Reforço', dueDate: '2026-09-12', status: 'OVERDUE', daysOverdue: 18, daysUntil: null, lastVaccinationId: 'x1' },
      { animal: animalRef('a3', 'Luna', 'Cadela'), address: enderecoRef, vaccine: { id: 'v2', name: 'V10' }, doseLabel: 'Reforço', dueDate: '2026-09-20', status: 'OVERDUE', daysOverdue: 10, daysUntil: null, lastVaccinationId: 'x2' },
      { animal: animalRef('a1', 'Thor'), address: enderecoRef, vaccine: { id: 'v3', name: 'Antirrábica' }, doseLabel: 'Anual', dueDate: '2026-10-18', status: 'DUE_SOON', daysOverdue: null, daysUntil: 18, lastVaccinationId: 'x3' },
    ],
    expectedBirths: [{ animal: animalRef('a4', 'Nuvem', 'Coelha'), address: enderecoRef, expectedBirthDate: '2026-10-07', gestationDay: 24, gestationLengthDays: 31, status: 'PREGNANT', sourceEventId: 'ev1' }],
    feeding: {
      adherence7dPercent: 86,
      pendingTodayCount: 6,
      pendingToday: [
        { animal: animalRef('a1', 'Thor'), food: { id: 'f1', name: 'Ração terapêutica' }, scheduledAt: '2026-09-30T15:00:00Z', state: 'PENDING', lateMinutes: null, planItemId: 'p1' },
        { animal: animalRef('a5', 'Mel', 'Gata'), food: { id: 'f2', name: 'Ração úmida' }, scheduledAt: '2026-09-30T14:00:00Z', state: 'LATE', lateMinutes: 130, planItemId: 'p2' },
      ],
    },
    ...p,
  }
}

export const MOTIVOS = [
  { id: 'd2', code: 'DR-02', label: 'Erro de aferição', requiresNote: false, displayOrder: 2 },
  { id: 'd1', code: 'DR-01', label: 'Falso positivo: animal agitado na aferição', requiresNote: false, displayOrder: 1 },
  { id: 'd9', code: 'DR-99', label: 'Outro (exige observação)', requiresNote: true, displayOrder: 9 },
]

export const CATALOGO = {
  species: [
    { id: 's1', code: 'DOG', name: 'Cão', namePlural: 'Cães', displayOrder: 1 },
    { id: 's2', code: 'CAT', name: 'Gato', namePlural: 'Gatos', displayOrder: 2 },
  ],
  dismissReasons: MOTIVOS,
}

/** Usuário logado na SessaoStore (singleton recriado), sem rede. */
export function entrarComo(profile: Perfil): SessaoStore {
  const s = SessaoStore.recriar()
  s.estado.usuario = {
    id: 'u1', name: 'Usuário Teste', email: 't@t.com', profile, tutorId: null, companies: [], addresses: [],
    effectiveScope: { global: profile === 'ADMIN', companyIds: [], addressIds: [] }, counters: { openSyncConflicts: 0 }, displaySubtitle: '',
  } satisfies UserMe
  return s
}

/** Roteador de memória com as rotas que as views linkam; as páginas são vazias. */
export async function criarRoteadorDeTeste(inicial: string): Promise<Router> {
  const vazio = { render: () => null }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'painel', component: vazio },
      { path: '/agenda', name: 'agenda', component: vazio },
      { path: '/atendimentos', name: 'atendimentos', component: vazio },
      { path: '/sincronizacao', name: 'sincronizacao', component: vazio },
      { path: '/animais/:id', name: 'fichaAnimal', component: vazio },
      { path: '/:resto(.*)*', name: 'outra', component: vazio },
    ],
  })
  await router.push(inicial)
  await router.isReady()
  return router
}
