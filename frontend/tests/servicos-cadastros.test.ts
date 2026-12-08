import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { configurarSessao } from '@/services/api'
import { empresas, enderecos, escopoPortal, tutores, usuarios } from '@/services/admin'
import { ambiente } from '@/services/ambiente'
import { auditoria } from '@/services/auditoria'
import { catalogosAdmin, lerPacoteCatalogos, sugestoes } from '@/services/catalogosAdmin'
import { exportacoesParaDados, lgpd } from '@/services/lgpd'
import { relatorios } from '@/services/relatorios'
import { tutorArea } from '@/services/tutorArea'
import { comoLista } from '@/utils/lista'

const json = (c: unknown, status = 200): Response => new Response(JSON.stringify(c), { status, headers: { 'Content-Type': 'application/json' } })
const pagina = <T>(items: T[], nextCursor: string | null = null) => ({ items, nextCursor, totalCount: items.length })

type Chamada = { url: string; metodo: string; corpo: unknown; cabecalhos: Record<string, string> }
let f: ReturnType<typeof vi.fn>

function chamadas(): Chamada[] {
  return f.mock.calls.map(([url, init]) => {
    const i = init as RequestInit
    return { url: String(url), metodo: i.method ?? 'GET', corpo: i.body ? JSON.parse(String(i.body)) : undefined, cabecalhos: i.headers as Record<string, string> }
  })
}
const ultima = (): Chamada => chamadas()[chamadas().length - 1]

beforeEach(() => {
  configurarSessao({ obterAcesso: () => 'tk', renovar: async () => false, aoExpirar: () => undefined })
  f = vi.fn(async () => json({}))
  vi.stubGlobal('fetch', f)
})
afterEach(() => vi.unstubAllGlobals())

describe('usuários (U1 a U6)', () => {
  it('U3 cria por POST /admin/v1/users com o corpo do contrato', async () => {
    await usuarios.criar({ name: 'Ana', email: 'ana@x.com', profile: 'VET', companyIds: ['c1'], addressIds: ['a1'] })
    const c = ultima()
    expect(c.metodo).toBe('POST')
    expect(c.url).toBe('/api/admin/v1/users')
    expect(c.corpo).toEqual({ name: 'Ana', email: 'ana@x.com', profile: 'VET', companyIds: ['c1'], addressIds: ['a1'] })
  })

  it('U4 envia só o que mudou com baseVersion (PATCH)', async () => {
    await usuarios.atualizar('u 1', { baseVersion: 3, name: 'Novo' })
    const c = ultima()
    expect(c.metodo).toBe('PATCH')
    expect(c.url).toBe('/api/admin/v1/users/u%201')
    expect(c.corpo).toEqual({ baseVersion: 3, name: 'Novo' })
  })

  it('U6 substitui os vínculos por PUT em /links', async () => {
    await usuarios.substituirVinculos('u1', { companyIds: ['c1', 'c2'], addressIds: ['a1'] })
    const c = ultima()
    expect(c.metodo).toBe('PUT')
    expect(c.url).toBe('/api/admin/v1/users/u1/links')
    expect(c.corpo).toEqual({ companyIds: ['c1', 'c2'], addressIds: ['a1'] })
  })

  it('U5 inativa por DELETE', async () => {
    f.mockResolvedValueOnce(new Response(null, { status: 204 }))
    await usuarios.inativar('u1')
    expect(ultima().metodo).toBe('DELETE')
    expect(ultima().url).toBe('/api/admin/v1/users/u1')
  })

  it('U1: mudar o filtro muda a URL buscada (paginador lê o filtro a cada carga)', async () => {
    f.mockImplementation(async () => json(pagina([])))
    let q = 'ana'
    const p = usuarios.paginador(() => ({ q }))
    await p.carregarPrimeira()
    expect(chamadas()[0].url).toContain('q=ana')
    expect(chamadas()[0].url).toContain('sort=name')
    q = 'bia'
    await p.carregarPrimeira()
    expect(chamadas()[1].url).toContain('q=bia')
    expect(chamadas()[1].url).not.toContain('q=ana')
  })
})

describe('empresas, endereços e tutores', () => {
  it('C4 e D4 usam PATCH com baseVersion; D1 filtra por empresa', async () => {
    await empresas.atualizar('c1', { baseVersion: 2, tradeName: 'Nova' })
    expect(ultima().metodo).toBe('PATCH')
    expect(ultima().url).toBe('/api/admin/v1/companies/c1')
    await enderecos.atualizar('a1', { baseVersion: 1, city: 'Tubarão' })
    expect(ultima().url).toBe('/api/admin/v1/addresses/a1')
    f.mockResolvedValueOnce(json(pagina([])))
    await enderecos.daEmpresa('c1')
    expect(ultima().url).toContain('companyId=c1')
    expect(ultima().url).toContain('status=ACTIVE')
  })

  it('carregarTodas segue o cursor até acabar (W2)', async () => {
    f.mockResolvedValueOnce(json(pagina([{ id: 'a1' }], 'cur2'))).mockResolvedValueOnce(json(pagina([{ id: 'a2' }])))
    const r = await escopoPortal.enderecos('c1')
    expect(r.map((x) => x.id)).toEqual(['a1', 'a2'])
    expect(chamadas()[1].url).toContain('cursor=cur2')
  })

  it('T1 busca tutor pelo portal (/web/v1/tutors?q=)', async () => {
    f.mockResolvedValueOnce(json(pagina([])))
    await tutores.buscar('maria')
    expect(ultima().url).toContain('/api/web/v1/tutors')
    expect(ultima().url).toContain('q=maria')
  })
})

describe('catálogos (K1 a K8, W3, W4)', () => {
  it('K4 em catálogo versionado informa que criou versão; em outro, altera no lugar', async () => {
    f.mockImplementation(async () => json({ id: 'n1', ruleVersion: 3 }, 201))
    const a = await catalogosAdmin.atualizar('reference-ranges', 'r1', { baseVersion: 2, max: 39.5 }, true)
    expect(ultima().metodo).toBe('PATCH')
    expect(ultima().url).toBe('/api/admin/v1/catalogs/reference-ranges/r1')
    expect(ultima().corpo).toEqual({ baseVersion: 2, max: 39.5 })
    expect(a.criouVersao).toBe(true)
    const b = await catalogosAdmin.atualizar('foods', 'f1', { baseVersion: 1, name: 'Ração' }, false)
    expect(b.criouVersao).toBe(false)
  })

  it('K6 valida por POST /validate e K5 inativa por DELETE', async () => {
    await catalogosAdmin.validar('alert-rules', 'x1')
    expect(ultima().metodo).toBe('POST')
    expect(ultima().url).toBe('/api/admin/v1/catalogs/alert-rules/x1/validate')
    f.mockResolvedValueOnce(new Response(null, { status: 204 }))
    await catalogosAdmin.inativar('alert-rules', 'x1')
    expect(ultima().metodo).toBe('DELETE')
  })

  it('histórico de versões: K1 com includeRetired e q, filtrando pelo code exato', async () => {
    f.mockResolvedValueOnce(
      json(pagina([
        { id: '1', code: 'FC-01', ruleVersion: 1, active: false, retiredAt: '2026-02-01T00:00:00Z' },
        { id: '2', code: 'FC-01', ruleVersion: 2, active: true },
        { id: '3', code: 'FC-010', ruleVersion: 1, active: true },
      ])),
    )
    const r = await catalogosAdmin.historicoDeVersoes('alert-rules', 'FC-01')
    expect(ultima().url).toContain('includeRetired=true')
    expect(ultima().url).toContain('q=FC-01')
    expect(r.map((i) => i.id)).toEqual(['1', '2'])
  })

  it('K8 rejeita com nota, W4 sugere e W3 lê o pacote pelo portal', async () => {
    await sugestoes.revisar('s1', { decision: 'REJECT', reviewNote: 'Sem fonte' })
    expect(ultima().url).toBe('/api/admin/v1/catalog-suggestions/s1/review')
    expect(ultima().corpo).toEqual({ decision: 'REJECT', reviewNote: 'Sem fonte' })
    await sugestoes.criar({ catalog: 'vaccines', payload: { name: 'X' }, justification: 'porque' })
    expect(ultima().url).toBe('/api/web/v1/catalog-suggestions')
    await lerPacoteCatalogos()
    expect(ultima().url).toBe('/api/web/v1/catalogs')
  })
})

describe('auditoria, LGPD e exportação para dados', () => {
  it('L1 pede os mais recentes primeiro e repassa os filtros', async () => {
    f.mockImplementation(async () => json(pagina([])))
    await auditoria.paginador(() => ({ action: 'EXPORT', entity: 'tutor' })).carregarPrimeira()
    expect(ultima().url).toContain('/api/admin/v1/audit-log')
    expect(ultima().url).toContain('sort=-occurredAt')
    expect(ultima().url).toContain('action=EXPORT')
    expect(ultima().url).toContain('entity=tutor')
  })

  it('P1 e P3 são GET; P2 envia a confirmação ANONIMIZAR e o motivo', async () => {
    await lgpd.exportarDadosDoTutor('t1')
    expect(ultima().metodo).toBe('GET')
    expect(ultima().url).toBe('/api/admin/v1/tutors/t1/personal-data')
    await lgpd.exportarMeusDados()
    expect(ultima().url).toBe('/api/web/v1/me/personal-data')
    await lgpd.anonimizar('t1', { confirmation: 'ANONIMIZAR', reason: 'Pedido do titular' })
    expect(ultima().metodo).toBe('POST')
    expect(ultima().url).toBe('/api/admin/v1/tutors/t1/anonymize')
    expect(ultima().corpo).toEqual({ confirmation: 'ANONIMIZAR', reason: 'Pedido do titular' })
  })

  it('X1 dispara por POST e X2 lista', async () => {
    await exportacoesParaDados.disparar()
    expect(ultima().metodo).toBe('POST')
    expect(ultima().url).toBe('/api/admin/v1/data-export-runs')
    f.mockResolvedValueOnce(json(pagina([])))
    await exportacoesParaDados.paginador(() => ({})).carregarPrimeira()
    expect(ultima().url).toContain('/data-export-runs')
  })
})

describe('ambiente, relatórios e área do tutor', () => {
  it('R6 corrige em /corrections e M2 filtra pelo endereço', async () => {
    await ambiente.corrigir('e1', { addressId: 'a1', eventAt: '2026-10-01T10:00:00Z', items: [], correctionReason: 'Item errado' })
    expect(ultima().url).toBe('/api/web/v1/environment-assessments/e1/corrections')
    expect(ultima().corpo).toMatchObject({ correctionReason: 'Item errado' })
    f.mockResolvedValueOnce(json(pagina([])))
    await ambiente.paginador('a1').carregarPrimeira()
    expect(ultima().url).toContain('addressId=a1')
  })

  it('G1 envia escopo e período; G2 pede CSV com Accept text/csv e resposta em blob', async () => {
    await relatorios.resumo({ scope: 'ADDRESS', id: 'a1', from: '2026-10-01T03:00:00.000Z', to: '2026-10-31T02:59:59.000Z' })
    expect(ultima().url).toContain('/api/web/v1/reports/summary')
    expect(ultima().url).toContain('scope=ADDRESS')
    f.mockResolvedValueOnce(new Response('a;b\n1;2', { status: 200, headers: { 'Content-Type': 'text/csv' } }))
    const blob = await relatorios.exportarCsv({ kind: 'MEASUREMENTS', from: 'x', to: 'y', addressId: 'a1' })
    expect(ultima().url).toContain('/api/web/v1/exports/clinical-records')
    expect(ultima().url).toContain('format=csv')
    expect(ultima().url).toContain('kind=MEASUREMENTS')
    expect(ultima().cabecalhos.Accept).toBe('text/csv')
    expect(Object.prototype.toString.call(blob)).toBe("[object Blob]")
  })

  it('F6 marca a execução e R5 corrige a própria marcação', async () => {
    await tutorArea.marcarExecucao({ planItemId: 'i1', scheduledAt: '2026-10-01T11:00:00Z', status: 'DONE', eventAt: '2026-10-01T11:05:00Z' })
    expect(ultima().url).toBe('/api/web/v1/feeding-executions')
    await tutorArea.corrigirExecucao('x1', { planItemId: 'i1', scheduledAt: '2026-10-01T11:00:00Z', status: 'PARTIAL', actualQuantity: 50, eventAt: '2026-10-01T12:00:00Z', correctionReason: 'Comeu só metade' })
    expect(ultima().url).toBe('/api/web/v1/feeding-executions/x1/corrections')
  })

  it('comoLista aceita página ou lista simples', () => {
    expect(comoLista({ items: [1, 2], nextCursor: null, totalCount: 2 })).toEqual([1, 2])
    expect(comoLista([3])).toEqual([3])
    expect(comoLista(null)).toEqual([])
  })
})
