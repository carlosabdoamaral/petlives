import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ProblemaApi, configurarSessao } from '@/services/api'
import { adicionarIdentificador, atualizarAnimal, buscarAnimais, criarAnimal, obterAnimal, obterGenealogia, paginadorAnimais } from '@/services/animais'
import { buscarTutores, obterTutor } from '@/services/tutores'
import { buscarCatalogos, listarEmpresas, listarEnderecos } from '@/services/catalogos'
import { corrigirAfericao, obterSerie, paginadorLinhaDoTempo } from '@/services/registroClinico'
import { descartarAlerta, listarAlertasAtivosDoAnimal, reconhecerAlerta, resolverAlerta } from '@/services/alertas'
import { listarVacinasDoAnimal, registrarVacinacao } from '@/services/vacinas'
import { obterReproducao, registrarEventoReprodutivo } from '@/services/reproducao'
import { criarPlano, criarVersaoDoPlano, listarOcorrencias, listarPlanosDoAnimal, marcarExecucao, obterAderencia } from '@/services/planoAlimentar'

const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })
const pagina = (items: unknown[], nextCursor: string | null = null, totalCount = items.length) => ({ items, nextCursor, totalCount })

let f: ReturnType<typeof vi.fn>

function ultima() {
  const [url, init] = f.mock.calls[f.mock.calls.length - 1] as [string, RequestInit | undefined]
  const u = new URL(String(url), 'http://x')
  return { caminho: u.pathname, consulta: Object.fromEntries(u.searchParams.entries()), metodo: init?.method ?? 'GET', corpo: init?.body ? JSON.parse(String(init.body)) : undefined }
}

beforeEach(() => {
  configurarSessao({ obterAcesso: () => 'tk', renovar: async () => false, aoExpirar: () => {} })
  f = vi.fn(async () => json({}))
  vi.stubGlobal('fetch', f)
})
afterEach(() => vi.unstubAllGlobals())

describe('animais', () => {
  it('lista com cursor, ordem por nome e filtros; "Carregar mais" acumula e calcula os restantes', async () => {
    f.mockResolvedValueOnce(json(pagina([{ id: 'a1' }, { id: 'a2' }], 'c2', 5))).mockResolvedValueOnce(json(pagina([{ id: 'a3' }], null, 5)))
    const p = paginadorAnimais(() => ({ q: 'thor', speciesId: 'sp1', status: 'ACTIVE' }))
    await p.carregarPrimeira()
    expect(ultima().caminho).toBe('/api/web/v1/animals')
    expect(ultima().consulta).toMatchObject({ q: 'thor', speciesId: 'sp1', status: 'ACTIVE', sort: 'name', limit: '20' })
    expect(p.restantes).toBe(3)
    await p.carregarMais()
    expect(ultima().consulta.cursor).toBe('c2')
    expect(p.itens.map((i) => i.id)).toEqual(['a1', 'a2', 'a3'])
    expect(p.temMais).toBe(false)
  })

  it('busca pontual, detalhe, criação, PATCH com baseVersion, identificador e genealogia', async () => {
    await buscarAnimais('luna', { speciesId: 'sp1' })
    expect(ultima().consulta).toMatchObject({ q: 'luna', speciesId: 'sp1', limit: '10' })

    await obterAnimal('a 1')
    expect(ultima().caminho).toBe('/api/web/v1/animals/a%201')

    await criarAnimal({ name: 'Thor', speciesId: 'sp1', breedKind: 'UNDEFINED', sex: 'MALE', addressId: 'e1' })
    expect(ultima()).toMatchObject({ metodo: 'POST', caminho: '/api/web/v1/animals' })

    await atualizarAnimal('a1', { name: 'Thor II', baseVersion: 3 })
    expect(ultima()).toMatchObject({ metodo: 'PATCH', caminho: '/api/web/v1/animals/a1', corpo: { name: 'Thor II', baseVersion: 3 } })

    await adicionarIdentificador('a1', { type: 'MICROCHIP', value: '985112004771233' })
    expect(ultima()).toMatchObject({ metodo: 'POST', caminho: '/api/web/v1/animals/a1/identifiers' })

    await obterGenealogia('a1')
    expect(ultima().consulta).toEqual({ depth: '3' })
  })

  it('409 de microchip duplicado chega como ProblemaApi com o erro do campo', async () => {
    f.mockResolvedValueOnce(
      new Response(
        JSON.stringify({ type: 'urn:petlives:problem:identifier-already-used', title: 'Identificador já usado', status: 409, errors: [{ field: 'identifiers[0].value', code: 'UNIQUE', message: 'Este microchip já está no animal Luna.' }] }),
        { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
      ),
    )
    const e = await criarAnimal({ name: 'X', speciesId: 's', breedKind: 'UNDEFINED', sex: 'MALE', addressId: 'e' }).catch((x: unknown) => x)
    expect(e).toBeInstanceOf(ProblemaApi)
    expect((e as ProblemaApi).slug).toBe('identifier-already-used')
    expect((e as ProblemaApi).mensagemDoCampo('identifiers[0].value')).toBe('Este microchip já está no animal Luna.')
  })
})

describe('tutores e catálogos', () => {
  it('só leitura: busca e detalhe de tutor; catálogo, empresas e endereços', async () => {
    await buscarTutores('rafael', 'c1')
    expect(ultima()).toMatchObject({ metodo: 'GET', caminho: '/api/web/v1/tutors', consulta: { q: 'rafael', companyId: 'c1' } })
    await obterTutor('t1')
    expect(ultima().caminho).toBe('/api/web/v1/tutors/t1')
    await buscarCatalogos()
    expect(ultima().caminho).toBe('/api/web/v1/catalogs')
    await listarEmpresas('uni')
    expect(ultima().caminho).toBe('/api/web/v1/companies')
    await listarEnderecos('c1')
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/addresses', consulta: { companyId: 'c1' } })
  })
})

describe('registro clínico (ficha)', () => {
  it('R1: correção posta em /measurements/{id}/corrections com o motivo', async () => {
    await corrigirAfericao('m1', { numericValue: 32.1, unit: 'kg', eventAt: '2026-09-12T13:20:00Z', correctionReason: 'troca de dígitos; a balança indicava 32,1 kg' })
    const u = ultima()
    expect(u.metodo).toBe('POST')
    expect(u.caminho).toBe('/api/web/v1/measurements/m1/corrections')
    expect(u.corpo.correctionReason).toContain('balança')
    expect(u.corpo.type).toBeUndefined()
  })

  it('H1: linha do tempo por cursor, 4 itens por página e tipos separados por vírgula', async () => {
    f.mockResolvedValueOnce(json(pagina([{ id: 'i1' }], 'c2', 44)))
    const p = paginadorLinhaDoTempo('a1', () => ({ kinds: ['ENCOUNTER', 'VACCINATION'] }))
    await p.carregarPrimeira()
    expect(ultima().caminho).toBe('/api/web/v1/animals/a1/timeline')
    expect(ultima().consulta).toMatchObject({ limit: '4', kinds: 'ENCOUNTER,VACCINATION' })
    expect(p.restantes).toBe(43)
  })

  it('H2 série, alertas ativos do animal e ações de alerta', async () => {
    await obterSerie('a1', 'WEIGHT')
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/animals/a1/series', consulta: { type: 'WEIGHT' } })
    await listarAlertasAtivosDoAnimal('a1')
    expect(ultima().consulta).toMatchObject({ animalId: 'a1', tab: 'ACTIVE' })
    await reconhecerAlerta('al1', 2)
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/alerts/al1/acknowledge', corpo: { baseVersion: 2 } })
    await resolverAlerta('al1', 'repetida a aferição')
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/alerts/al1/resolve', corpo: { note: 'repetida a aferição' } })
    await descartarAlerta('al1', 'FALSE_POSITIVE', undefined, 3)
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/alerts/al1/dismiss', corpo: { reasonCode: 'FALSE_POSITIVE', baseVersion: 3 } })
  })
})

describe('vacinas, reprodução e plano alimentar', () => {
  it('vacinas: aceita Page ou array e registra por POST /vaccinations', async () => {
    f.mockResolvedValueOnce(json(pagina([{ id: 'v1' }]))).mockResolvedValueOnce(json([{ id: 'v2' }]))
    expect((await listarVacinasDoAnimal('a1')).map((v) => v.id)).toEqual(['v1'])
    expect((await listarVacinasDoAnimal('a1')).map((v) => v.id)).toEqual(['v2'])
    await registrarVacinacao({ animalId: 'a1', vaccineId: 'vc', doseKind: 'BOOSTER', lotNumber: 'L1', eventAt: '2026-08-15T13:05:00Z' })
    const u = ultima()
    expect(u).toMatchObject({ metodo: 'POST', caminho: '/api/web/v1/vaccinations' })
    // A próxima dose é calculada pela API: o cliente não envia quando o veterinário não ajusta.
    expect(u.corpo.nextDoseDueDate).toBeUndefined()
  })

  it('reprodução: estado derivado e registro de evento', async () => {
    await obterReproducao('a1')
    expect(ultima().caminho).toBe('/api/web/v1/animals/a1/reproduction')
    await registrarEventoReprodutivo({ animalId: 'a1', type: 'HEAT', eventAt: '2026-09-01T12:00:00Z' })
    expect(ultima()).toMatchObject({ metodo: 'POST', caminho: '/api/web/v1/reproductive-events' })
  })

  it('plano alimentar: planos, versão nova, ocorrências, execução e aderência', async () => {
    f.mockResolvedValueOnce(json([{ id: 'p1' }]))
    expect((await listarPlanosDoAnimal('a1'))[0].id).toBe('p1')
    const versao = { validFrom: '2026-10-01', goal: 'MAINTENANCE' as const, prescribedAt: '2026-10-01T12:00:00Z', changeReason: 'ajuste', items: [{ foodId: 'fd', quantity: 320, unit: 'g' as const, scheduleTimes: ['07:00'] }] }
    await criarPlano({ animalId: 'a1', version: { ...versao, changeReason: undefined } })
    expect(ultima().caminho).toBe('/api/web/v1/feeding-plans')
    await criarVersaoDoPlano('p1', versao)
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/feeding-plans/p1/versions', corpo: { changeReason: 'ajuste' } })
    await listarOcorrencias('p1')
    expect(ultima().caminho).toBe('/api/web/v1/feeding-plans/p1/occurrences')
    await marcarExecucao({ planItemId: 'it1', scheduledAt: '2026-10-01T10:00:00Z', status: 'PARTIAL', actualQuantity: 200, eventAt: '2026-10-01T10:05:00Z' })
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/feeding-executions', corpo: { status: 'PARTIAL', actualQuantity: 200 } })
    await obterAderencia({ animalId: 'a1' })
    expect(ultima()).toMatchObject({ caminho: '/api/web/v1/feeding/adherence', consulta: { animalId: 'a1' } })
  })
})
