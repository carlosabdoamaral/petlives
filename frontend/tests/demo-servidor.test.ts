import { beforeEach, describe, expect, it } from 'vitest'
import { CHAVE_DEMO, gravarAgora, limparBanco } from '@/demo/banco'
import { demoFetch } from '@/demo/servidor'
import { SENHA_DEMO, USUARIOS_DEMO } from '@/demo/usuariosDemo'
import type { AnimalSummary } from '@/types/animal'
import type { EncounterDto, MeasurementCreatedResponse } from '@/types/clinico'
import type { Page } from '@/types/api'
import type { TokenResponse } from '@/types/usuario'

const WEB = '/api/web/v1'
const ADMIN = '/api/admin/v1'

async function chamar(metodo: string, caminho: string, token: string | null, corpo?: unknown): Promise<Response> {
  return demoFetch(caminho, {
    method: metodo,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
  })
}

async function entrar(email: string, senha = SENHA_DEMO): Promise<TokenResponse> {
  const r = await chamar('POST', `${WEB}/auth/login`, null, { email, password: senha })
  expect(r.status).toBe(200)
  return (await r.json()) as TokenResponse
}

const maria = 'maria.bernardo@demo.petlives'

beforeEach(() => {
  limparBanco()
})

describe('servidor simulado: autenticação', () => {
  it('entra com qualquer usuário da demonstração e a senha "demo"', async () => {
    for (const u of USUARIOS_DEMO) {
      const t = await entrar(u.email)
      expect(t.user.email).toBe(u.email)
      expect(t.user.profile).toBe(u.perfil)
      expect(t.accessToken).toBeTruthy()
    }
  })

  it('recusa senha errada com problem+json e mensagem única', async () => {
    const r = await chamar('POST', `${WEB}/auth/login`, null, { email: maria, password: 'errada' })
    expect(r.status).toBe(401)
    expect(r.headers.get('Content-Type')).toContain('application/problem+json')
    const p = await r.json()
    expect(p.type).toBe('urn:petlives:problem:invalid-credentials')
  })

  it('exige token, renova pelo refresh e devolve o usuário em /me', async () => {
    expect((await chamar('GET', `${WEB}/animals`, null)).status).toBe(401)
    const t = await entrar(maria)
    const r = await chamar('POST', `${WEB}/auth/refresh`, null, { refreshToken: t.refreshToken })
    expect(r.status).toBe(200)
    const novo = (await r.json()) as TokenResponse
    const me = await (await chamar('GET', `${WEB}/me`, novo.accessToken)).json()
    expect(me.name).toContain('Maria Eduarda')
    expect(me.effectiveScope.global).toBe(false)
  })

  it('mostra "indisponível na demonstração" na recuperação de senha', async () => {
    for (const rota of ['forgot-password', 'reset-password']) {
      const r = await chamar('POST', `${WEB}/auth/${rota}`, null, { email: maria, token: 'x', newPassword: 'abc' })
      expect(r.status).toBe(503)
      expect((await r.json()).title).toBe('Indisponível na demonstração')
    }
  })
})

describe('servidor simulado: animais', () => {
  it('lista animais com paginação por cursor e o formato do contrato', async () => {
    const t = await entrar(maria)
    const r = await chamar('GET', `${WEB}/animals?limit=10&sort=name`, t.accessToken)
    expect(r.status).toBe(200)
    const pg = (await r.json()) as Page<AnimalSummary>
    expect(pg.items).toHaveLength(10)
    expect(pg.nextCursor).not.toBeNull()
    expect(pg.totalCount).toBeGreaterThan(30)
    const seguinte = (await (await chamar('GET', `${WEB}/animals?limit=10&sort=name&cursor=${pg.nextCursor}`, t.accessToken)).json()) as Page<AnimalSummary>
    expect(seguinte.items[0].id).not.toBe(pg.items[0].id)
    const luck = ((await (await chamar('GET', `${WEB}/animals?q=luck`, t.accessToken)).json()) as Page<AnimalSummary>).items[0]
    expect(luck.name).toBe('Luck')
    expect(luck.species.name).toContain('Ave')
    expect(luck.tutor?.name).toBeTruthy()
    expect(luck.tutorRedacted).toBe(false)
  })

  it('omite os dados do tutor para o observador (regra de ouro 2)', async () => {
    const t = await entrar('observador@demo.petlives')
    const pg = (await (await chamar('GET', `${WEB}/animals?limit=50`, t.accessToken)).json()) as Page<AnimalSummary>
    expect(pg.items.length).toBeGreaterThan(0)
    for (const a of pg.items) {
      expect(a.tutor).toBeNull()
      expect(a.tutorRedacted).toBe(true)
    }
    const tutores = await chamar('GET', `${WEB}/tutors`, t.accessToken)
    expect(tutores.status).toBe(403)
  })

  it('o tutor só enxerga os próprios animais e não recebe alertas', async () => {
    const t = await entrar('wagner@demo.petlives')
    const pg = (await (await chamar('GET', `${WEB}/animals?limit=100`, t.accessToken)).json()) as Page<AnimalSummary>
    expect(pg.totalCount).toBeGreaterThan(5)
    expect(pg.items.every((a) => a.tutor?.id === t.user.tutorId)).toBe(true)
    expect(pg.items.every((a) => a.activeAlerts.critical + a.activeAlerts.warning + a.activeAlerts.info === 0)).toBe(true)
    expect((await chamar('GET', `${WEB}/alerts`, t.accessToken)).status).toBe(403)
    expect((await chamar('GET', `${ADMIN}/users`, t.accessToken)).status).toBe(403)
  })
})

describe('servidor simulado: atendimento', () => {
  async function animalPorNome(token: string, nome: string): Promise<AnimalSummary> {
    const pg = (await (await chamar('GET', `${WEB}/animals?q=${encodeURIComponent(nome)}&limit=100`, token)).json()) as Page<AnimalSummary>
    const a = pg.items.find((x) => x.name === nome)
    if (!a) throw new Error(`animal ${nome} não encontrado`)
    return a
  }

  it('cria um atendimento, registra aferição com alerta, bloqueia valor impossível e encerra', async () => {
    const t = await entrar(maria)
    const thor = await animalPorNome(t.accessToken, 'Thor')
    const agora = new Date().toISOString()

    const criado = await chamar('POST', `${WEB}/encounters`, t.accessToken, { animalId: thor.id, reason: 'Revisão de rotina', startedAt: agora })
    expect(criado.status).toBe(201)
    const atendimento = (await criado.json()) as EncounterDto
    expect(atendimento.status).toBe('OPEN')
    expect(atendimento.vet.name).toContain('Maria Eduarda')
    expect(atendimento.references.length).toBeGreaterThan(0)

    // Limite rígido bloqueia (422) e sugere o valor com a vírgula no lugar.
    const impossivel = await chamar('POST', `${WEB}/encounters/${atendimento.id}/measurements`, t.accessToken, { type: 'TEMPERATURE', numericValue: 398, unit: '°C', method: 'RECTAL', eventAt: agora })
    expect(impossivel.status).toBe(422)
    const erro = await impossivel.json()
    expect(erro.errors[0].code).toBe('HARD_LIMIT')
    expect(erro.errors[0].suggestion).toBe(39.8)

    // Faixa de referência só gera alerta, nunca bloqueia.
    const febre = await chamar('POST', `${WEB}/encounters/${atendimento.id}/measurements`, t.accessToken, { type: 'TEMPERATURE', numericValue: 40.6, unit: '°C', method: 'RECTAL', eventAt: agora })
    expect(febre.status).toBe(201)
    const resultado = (await febre.json()) as MeasurementCreatedResponse
    expect(resultado.measurement.referenceStatus).toBe('ABOVE')
    expect(resultado.alerts.length).toBeGreaterThan(0)

    const fim = await chamar('POST', `${WEB}/encounters/${atendimento.id}/finish`, t.accessToken, { notes: 'Encerrado na demonstração.' })
    expect(fim.status).toBe(200)
    expect(((await fim.json()) as EncounterDto).status).toBe('FINISHED')

    const lido = (await (await chamar('GET', `${WEB}/encounters/${atendimento.id}`, t.accessToken)).json()) as EncounterDto
    expect(lido.measurements).toHaveLength(1)

    // Atendimento encerrado não aceita novas aferições; correção gera nova versão (append-only).
    const tarde = await chamar('POST', `${WEB}/encounters/${atendimento.id}/measurements`, t.accessToken, { type: 'HEART_RATE', numericValue: 90, unit: 'bpm', eventAt: agora })
    expect(tarde.status).toBe(409)
    const correcao = await chamar('POST', `${WEB}/measurements/${resultado.measurement.id}/corrections`, t.accessToken, { numericValue: 38.6, unit: '°C', method: 'RECTAL', eventAt: agora, correctionReason: 'Erro de digitação' })
    expect(correcao.status).toBe(201)
    const corrigida = (await correcao.json()) as MeasurementCreatedResponse
    expect(corrigida.measurement.previousVersionId).toBe(resultado.measurement.id)
    expect(corrigida.measurement.referenceStatus).toBe('WITHIN')
  })

  it('persiste no localStorage e o observador não grava', async () => {
    const t = await entrar(maria)
    const thor = await animalPorNome(t.accessToken, 'Thor')
    await chamar('POST', `${WEB}/encounters`, t.accessToken, { animalId: thor.id, startedAt: new Date().toISOString() })
    gravarAgora()
    const guardado = JSON.parse(localStorage.getItem(CHAVE_DEMO) ?? '{}')
    expect(guardado.banco.encounters.some((e: { animalId: string; status: string }) => e.animalId === thor.id && e.status === 'OPEN')).toBe(true)

    const obs = await entrar('observador@demo.petlives')
    const negado = await chamar('POST', `${WEB}/encounters`, obs.accessToken, { animalId: thor.id, startedAt: new Date().toISOString() })
    expect(negado.status).toBe(403)
  })
})

describe('servidor simulado: demais telas', () => {
  it('responde o painel, a central de alertas, os conflitos e o relatório', async () => {
    const t = await entrar(maria)
    const painel = await (await chamar('GET', `${WEB}/dashboard/today`, t.accessToken)).json()
    expect(painel.animals.activeTotal).toBeGreaterThan(30)
    expect(painel.alerts.activeTotal).toBeGreaterThan(0)
    const alertas = (await (await chamar('GET', `${WEB}/alerts?tab=ACTIVE`, t.accessToken)).json()) as Page<{ severity: string }>
    expect(alertas.items.some((a) => a.severity === 'CRITICAL')).toBe(true)
    const conflitos = (await (await chamar('GET', `${WEB}/sync-conflicts?state=OPEN`, t.accessToken)).json()) as Page<unknown>
    expect(conflitos.totalCount).toBeGreaterThanOrEqual(1)
    const ends = (await (await chamar('GET', `${WEB}/addresses`, t.accessToken)).json()) as Page<{ id: string }>
    const hoje = new Date().toISOString().slice(0, 10)
    const relatorio = await chamar('GET', `${WEB}/reports/summary?scope=ADDRESS&id=${ends.items[0].id}&from=2020-01-01&to=${hoje}`, t.accessToken)
    expect(relatorio.status).toBe(200)
    const csv = await chamar('GET', `${WEB}/exports/clinical-records?kind=MEASUREMENTS&from=2020-01-01&to=${hoje}`, t.accessToken)
    expect(csv.headers.get('Content-Type')).toContain('text/csv')
  })

  it('endpoint não implementado devolve página vazia (leitura) ou aviso claro (escrita), sem quebrar', async () => {
    const t = await entrar(maria)
    const vazio = await chamar('GET', `${WEB}/algo-que-nao-existe`, t.accessToken)
    expect(vazio.status).toBe(200)
    expect(await vazio.json()).toEqual({ items: [], nextCursor: null, totalCount: 0 })
    const escrita = await chamar('POST', `${WEB}/sync/push`, t.accessToken, { deviceId: 'x', operations: [] })
    expect(escrita.status).toBe(503)
  })

  it('o administrador cadastra usuário e o catálogo versionado cria nova versão', async () => {
    const t = await entrar('admin@demo.petlives')
    const lista = (await (await chamar('GET', `${ADMIN}/users`, t.accessToken)).json()) as Page<{ id: string }>
    expect(lista.totalCount).toBeGreaterThanOrEqual(8)
    const criado = await chamar('POST', `${ADMIN}/users`, t.accessToken, { name: 'Nova Pessoa', email: 'nova@demo.petlives', profile: 'OBSERVER', companyIds: [], addressIds: [] })
    expect(criado.status).toBe(201)
    expect((await entrar('nova@demo.petlives')).user.profile).toBe('OBSERVER')
    const regras = (await (await chamar('GET', `${ADMIN}/catalogs/alert-rules`, t.accessToken)).json()) as Page<{ id: string; ruleVersion: number; description?: string }>
    const r = regras.items[0]
    const nova = await chamar('PATCH', `${ADMIN}/catalogs/alert-rules/${r.id}`, t.accessToken, { description: 'Descrição ajustada' })
    expect(nova.status).toBe(201)
    expect((await nova.json()).ruleVersion).toBe(r.ruleVersion + 1)
  })
})
