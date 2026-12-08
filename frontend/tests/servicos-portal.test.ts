import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { descartarAlerta, paginadorAlertas, reconhecerAlerta, resolverAlerta } from '@/services/alertas'
import { paginadorExecucoesPendentes, paginadorPartos, paginadorVacinas } from '@/services/agenda'
import { obterAderencia } from '@/services/planoAlimentar'
import { paginadorAtendimentos } from '@/services/atendimentos'
import { paginadorConflitos, resolverConflito } from '@/services/conflitos'
import { limparCatalogoLeve, listarEspecies, listarLocais, listarMotivosDescarte } from '@/services/filtros'
import { obterPainelHoje } from '@/services/painel'
import { alerta, CATALOGO, pagina, painel, simularApi } from './helpers/portal'

beforeEach(() => limparCatalogoLeve())
afterEach(() => vi.unstubAllGlobals())

describe('services/alertas', () => {
  it('lista alertas com tab, filtros e limite (L2) e usa cursor na página seguinte', async () => {
    const { chamadas } = simularApi((c) => (c.url.searchParams.get('cursor') ? pagina([alerta({ id: 'b' })], null, 2) : pagina([alerta({ id: 'a' })], 'c2', 2)))
    const p = paginadorAlertas(() => ({ tab: 'DISMISSED', addressId: 'e1', speciesId: undefined, limit: 5 }))
    await p.carregarPrimeira()
    await p.carregarMais()
    expect(chamadas[0].caminho).toBe('/web/v1/alerts')
    expect(chamadas[0].url.searchParams.get('tab')).toBe('DISMISSED')
    expect(chamadas[0].url.searchParams.get('addressId')).toBe('e1')
    expect(chamadas[0].url.searchParams.get('limit')).toBe('5')
    expect(chamadas[0].url.searchParams.has('speciesId')).toBe(false)
    expect(chamadas[1].url.searchParams.get('cursor')).toBe('c2')
    expect(p.itens.map((a) => a.id)).toEqual(['a', 'b'])
  })

  it('reconhecer (L4), resolver (L5) e descartar (L6) usam as rotas e corpos do contrato', async () => {
    const { chamadas } = simularApi(() => alerta())
    await reconhecerAlerta('x/1', 3)
    await resolverAlerta('x1', '  tratado  ')
    await resolverAlerta('x1')
    await descartarAlerta('x1', 'DR-01', 'agitado', 2)
    await descartarAlerta('x1', 'DR-02')
    expect(chamadas.map((c) => [c.metodo, c.caminho])).toEqual([
      ['POST', '/web/v1/alerts/x%2F1/acknowledge'],
      ['POST', '/web/v1/alerts/x1/resolve'],
      ['POST', '/web/v1/alerts/x1/resolve'],
      ['POST', '/web/v1/alerts/x1/dismiss'],
      ['POST', '/web/v1/alerts/x1/dismiss'],
    ])
    expect(chamadas[0].corpo).toEqual({ baseVersion: 3 })
    expect(chamadas[1].corpo).toEqual({ note: 'tratado' })
    expect(chamadas[2].corpo).toEqual({})
    expect(chamadas[3].corpo).toEqual({ reasonCode: 'DR-01', note: 'agitado', baseVersion: 2 })
    expect(chamadas[4].corpo).toEqual({ reasonCode: 'DR-02' })
  })
})

describe('services/filtros', () => {
  it('lê espécies e motivos de descarte do mesmo GET /catalogs (uma só requisição), ordenados', async () => {
    const { chamadas } = simularApi(() => ({ ...CATALOGO, species: [...CATALOGO.species].reverse() }))
    const [especies, motivos] = await Promise.all([listarEspecies(), listarMotivosDescarte()])
    expect(chamadas.filter((c) => c.caminho === '/web/v1/catalogs')).toHaveLength(1)
    expect(especies.map((e) => e.name)).toEqual(['Cão', 'Gato'])
    expect(motivos.map((m) => m.code)).toEqual(['DR-01', 'DR-02', 'DR-99'])
  })

  it('não guarda falha do catálogo: a próxima chamada tenta de novo', async () => {
    let n = 0
    simularApi(() => (++n === 1 ? new Response('x', { status: 500 }) : CATALOGO))
    await expect(listarEspecies()).rejects.toBeTruthy()
    expect((await listarEspecies()).length).toBe(2)
  })

  it('lista locais ativos seguindo o cursor, em ordem alfabética', async () => {
    const { chamadas } = simularApi((c) =>
      c.url.searchParams.get('cursor')
        ? pagina([{ id: 'e3', companyId: 'c', name: 'Abrigo', status: 'ACTIVE' }], null)
        : pagina([{ id: 'e1', companyId: 'c', name: 'Zona Sul', status: 'ACTIVE' }, { id: 'e2', companyId: 'c', name: 'Velho', status: 'INACTIVE' }], 'next'),
    )
    const locais = await listarLocais()
    expect(locais.map((l) => l.name)).toEqual(['Abrigo', 'Zona Sul'])
    expect(chamadas).toHaveLength(2)
    expect(chamadas[0].url.searchParams.get('limit')).toBe('100')
  })
})

describe('services de painel, agenda, conflitos e atendimentos', () => {
  it('painel (B1) envia addressId e speciesId só quando informados', async () => {
    const { chamadas } = simularApi(() => painel())
    await obterPainelHoje({ addressId: 'e1' })
    expect(chamadas[0].caminho).toBe('/web/v1/dashboard/today')
    expect(chamadas[0].url.searchParams.get('addressId')).toBe('e1')
    expect(chamadas[0].url.searchParams.has('speciesId')).toBe(false)
  })

  it('agenda: V4 com status e horizonte, Q3, F8 e F7', async () => {
    const { chamadas } = simularApi(() => pagina([]))
    await paginadorVacinas('OVERDUE', () => ({ addressId: 'e1' })).carregarPrimeira()
    await paginadorVacinas('DUE_SOON', () => ({ horizonDays: 60 })).carregarPrimeira()
    await paginadorPartos(() => ({ speciesId: 's1', horizonDays: 90 })).carregarPrimeira()
    await paginadorExecucoesPendentes(() => ({ from: '2026-09-24', to: '2026-09-30' })).carregarPrimeira()
    await obterAderencia({ addressId: 'e1', from: '2026-09-24', to: '2026-09-30' })
    expect(chamadas.map((c) => c.caminho)).toEqual([
      '/web/v1/vaccinations/agenda',
      '/web/v1/vaccinations/agenda',
      '/web/v1/reproductive-events/expected-births',
      '/web/v1/feeding-executions/pending',
      '/web/v1/feeding/adherence',
    ])
    expect(chamadas[0].url.searchParams.get('status')).toBe('OVERDUE')
    expect(chamadas[1].url.searchParams.get('status')).toBe('DUE_SOON')
    expect(chamadas[1].url.searchParams.get('horizonDays')).toBe('60')
    expect(chamadas[2].url.searchParams.get('speciesId')).toBe('s1')
    expect(chamadas[3].url.searchParams.get('from')).toBe('2026-09-24')
    expect(chamadas[4].url.searchParams.get('to')).toBe('2026-09-30')
  })

  it('conflitos: S1 com state e filtros, S3 com o corpo da escolha', async () => {
    const { chamadas } = simularApi(() => pagina([]))
    await paginadorConflitos(() => ({ state: 'OPEN', entity: 'animal', sourceDevice: 'APP_ANDROID' })).carregarPrimeira()
    await resolverConflito('c1', { resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })
    expect(chamadas[0].caminho).toBe('/web/v1/sync-conflicts')
    expect(chamadas[0].url.searchParams.get('state')).toBe('OPEN')
    expect(chamadas[0].url.searchParams.get('entity')).toBe('animal')
    expect(chamadas[1].caminho).toBe('/web/v1/sync-conflicts/c1/resolve')
    expect(chamadas[1].corpo).toEqual({ resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })
  })

  it('atendimentos: ordena por -startedAt e só envia hasAlerts quando verdadeiro', async () => {
    const { chamadas } = simularApi(() => pagina([]))
    await paginadorAtendimentos(() => ({ from: '2026-09-24', hasAlerts: false })).carregarPrimeira()
    await paginadorAtendimentos(() => ({ hasAlerts: true })).carregarPrimeira()
    expect(chamadas[0].caminho).toBe('/web/v1/encounters')
    expect(chamadas[0].url.searchParams.get('sort')).toBe('-startedAt')
    expect(chamadas[0].url.searchParams.has('hasAlerts')).toBe(false)
    expect(chamadas[1].url.searchParams.get('hasAlerts')).toBe('true')
  })
})
