import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  PaginadorCursor,
  ProblemaApi,
  apiWeb,
  configurarSessao,
  executarLimpadores,
  mensagemDeErro,
  montarUrl,
  requisitar,
  SESSAO_ENCERRADA,
} from '@/services/api'
import type { Page } from '@/types/api'

const problema = (status: number, corpo: Record<string, unknown>): Response =>
  new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/problem+json', 'X-Correlation-Id': 'cid-header' } })
const json = (corpo: unknown, status = 200): Response => new Response(JSON.stringify(corpo), { status, headers: { 'Content-Type': 'application/json' } })

let acesso: string | null
let renovar: ReturnType<typeof vi.fn>
let aoExpirar: ReturnType<typeof vi.fn>

beforeEach(() => {
  acesso = 'tk-velho'
  renovar = vi.fn(async () => {
    acesso = 'tk-novo'
    return true
  })
  aoExpirar = vi.fn()
  configurarSessao({ obterAcesso: () => acesso, renovar, aoExpirar })
})
afterEach(() => vi.unstubAllGlobals())

function chamadas(f: ReturnType<typeof vi.fn>) {
  return f.mock.calls.map(([url, init]) => ({ url: String(url), init: init as RequestInit, headers: (init as RequestInit).headers as Record<string, string> }))
}

describe('requisitar: cabeçalhos', () => {
  it('envia Bearer e um X-Correlation-Id diferente a cada requisição', async () => {
    const f = vi.fn(async () => json({ ok: 1 }))
    vi.stubGlobal('fetch', f)
    await requisitar('/web/v1/me')
    await requisitar('/web/v1/me')
    const [a, b] = chamadas(f)
    expect(a.url).toBe('/api/web/v1/me')
    expect(a.headers.Authorization).toBe('Bearer tk-velho')
    expect(a.headers['X-Correlation-Id']).toMatch(/^[0-9a-f-]{36}$/)
    expect(a.headers['X-Correlation-Id']).not.toBe(b.headers['X-Correlation-Id'])
  })

  it('rotas públicas não enviam Bearer e não tentam renovar em 401', async () => {
    const f = vi.fn(async () => problema(401, { type: 'urn:petlives:problem:invalid-credentials', title: 'Credenciais inválidas', status: 401 }))
    vi.stubGlobal('fetch', f)
    const erro = await requisitar('/web/v1/auth/login', { metodo: 'POST', corpo: { email: 'a', password: 'b' }, autenticada: false }).catch((e: unknown) => e)
    expect(erro).toBeInstanceOf(ProblemaApi)
    expect((erro as ProblemaApi).slug).toBe('invalid-credentials')
    expect(chamadas(f)[0].headers.Authorization).toBeUndefined()
    expect(renovar).not.toHaveBeenCalled()
    expect(aoExpirar).not.toHaveBeenCalled()
  })

  it('monta a consulta ignorando vazios', () => {
    expect(montarUrl('/web/v1/animals', { q: 'thor', cursor: null, limit: 20, status: '', ativo: false })).toBe('/api/web/v1/animals?q=thor&limit=20&ativo=false')
  })
})

describe('requisitar: renovação automática em 401', () => {
  it('renova uma vez e repete a requisição com o token novo', async () => {
    const f = vi.fn()
    f.mockResolvedValueOnce(problema(401, { title: 'Não autenticado', status: 401 })).mockResolvedValueOnce(json({ id: 'a1' }))
    vi.stubGlobal('fetch', f)
    await expect(requisitar('/web/v1/animals/a1')).resolves.toEqual({ id: 'a1' })
    expect(renovar).toHaveBeenCalledTimes(1)
    const c = chamadas(f)
    expect(c[0].headers.Authorization).toBe('Bearer tk-velho')
    expect(c[1].headers.Authorization).toBe('Bearer tk-novo')
  })

  it('várias requisições com 401 ao mesmo tempo disparam uma só renovação (single-flight)', async () => {
    const f = vi.fn(async (_url: unknown, init: RequestInit) => {
      const auth = (init.headers as Record<string, string>).Authorization
      return auth === 'Bearer tk-novo' ? json({ ok: true }) : problema(401, { status: 401, title: 'x' })
    })
    vi.stubGlobal('fetch', f)
    const r = await Promise.all([requisitar('/web/v1/a'), requisitar('/web/v1/b'), requisitar('/web/v1/c')])
    expect(r).toHaveLength(3)
    expect(renovar).toHaveBeenCalledTimes(1)
  })

  it('refresh recusado encerra a sessão e devolve o problema original', async () => {
    renovar.mockResolvedValue(false)
    vi.stubGlobal('fetch', vi.fn(async () => problema(401, { type: 'urn:petlives:problem:unauthorized', title: 'Não autenticado', status: 401 })))
    const erro = await requisitar('/web/v1/me').catch((e: unknown) => e)
    expect((erro as ProblemaApi).status).toBe(401)
    expect(aoExpirar).toHaveBeenCalledTimes(1)
  })

  it('segundo 401 depois de renovar encerra a sessão sem laço', async () => {
    const f = vi.fn(async () => problema(401, { status: 401, title: 'x' }))
    vi.stubGlobal('fetch', f)
    await requisitar('/web/v1/me').catch(() => undefined)
    expect(f).toHaveBeenCalledTimes(2)
    expect(renovar).toHaveBeenCalledTimes(1)
    expect(aoExpirar).toHaveBeenCalledTimes(1)
  })

  it('falha de rede na renovação não encerra a sessão', async () => {
    renovar.mockRejectedValue(new ProblemaApi({ status: 0 }))
    vi.stubGlobal('fetch', vi.fn(async () => problema(401, { status: 401, title: 'x' })))
    const erro = await requisitar('/web/v1/me').catch((e: unknown) => e)
    expect((erro as ProblemaApi).status).toBe(0)
    expect(aoExpirar).not.toHaveBeenCalled()
  })

  it('descarta a resposta de uma requisição feita antes do logout', async () => {
    let responder: (r: Response) => void = () => {}
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>((r) => (responder = r))))
    const pedido = requisitar('/web/v1/animals')
    executarLimpadores()
    responder(json({ items: ['da pessoa anterior'] }))
    const erro = await pedido.catch((e: unknown) => e)
    expect((erro as ProblemaApi).tipo).toBe(SESSAO_ENCERRADA)
  })
})

describe('ProblemaApi (RFC 7807)', () => {
  it('lê erros por campo, sugestão do limite rígido e extensões', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () =>
        problema(422, {
          type: 'urn:petlives:problem:hard-limit',
          title: 'Valor fora do limite',
          status: 422,
          detail: 'Valor impossível para cães.',
          instance: '/api/web/v1/encounters',
          correlationId: 'cid-corpo',
          lockedUntil: '2026-09-30T12:00:00Z',
          errors: [{ field: 'numericValue', code: 'HARD_LIMIT', message: 'Verifique a digitação.', min: 30, max: 45, unit: '°C', suggestion: 39.8 }],
        }),
      ),
    )
    const e = (await requisitar('/web/v1/encounters', { metodo: 'POST', corpo: {} }).catch((x: unknown) => x)) as ProblemaApi
    expect(e.status).toBe(422)
    expect(e.slug).toBe('hard-limit')
    expect(e.message).toBe('Valor impossível para cães.')
    expect(e.correlationId).toBe('cid-corpo')
    expect(e.mensagemDoCampo('numericValue')).toBe('Verifique a digitação.')
    expect(e.sugestao).toEqual({ campo: 'numericValue', valor: 39.8 })
    expect(e.extensoes.lockedUntil).toBe('2026-09-30T12:00:00Z')
  })

  it('corpo não JSON (502 de proxy) vira problema genérico em pt-BR, com o id do cabeçalho', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response('<html>Bad Gateway</html>', { status: 502, headers: { 'X-Correlation-Id': 'cid-502' } })))
    const e = (await requisitar('/web/v1/animals').catch((x: unknown) => x)) as ProblemaApi
    expect(e).toBeInstanceOf(ProblemaApi)
    expect(e.status).toBe(502)
    expect(e.correlationId).toBe('cid-502')
    expect(mensagemDeErro(e)).toMatch(/Falha na comunicação/)
  })

  it('erro de rede vira status 0 com mensagem de conexão', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => Promise.reject(new TypeError('Failed to fetch'))))
    const e = (await requisitar('/web/v1/animals').catch((x: unknown) => x)) as ProblemaApi
    expect(e.status).toBe(0)
    expect(mensagemDeErro(e)).toMatch(/Verifique a conexão/)
  })

  it('204 devolve undefined', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => new Response(null, { status: 204 })))
    await expect(apiWeb.excluir('/animals/a1')).resolves.toBeUndefined()
  })
})

describe('PaginadorCursor', () => {
  const pagina = (itens: number[], nextCursor: string | null, totalCount: number): Page<number> => ({ items: itens, nextCursor, totalCount })

  it('acumula páginas, calcula restantes e para sem cursor', async () => {
    const buscar = vi.fn(async (cursor: string | null) => (cursor === null ? pagina([1, 2], 'c2', 5) : cursor === 'c2' ? pagina([3, 4], 'c3', 5) : pagina([5], null, 5)))
    const p = new PaginadorCursor<number>(buscar)
    await p.carregarPrimeira()
    expect(p.itens).toEqual([1, 2])
    expect(p.restantes).toBe(3)
    expect(p.temMais).toBe(true)
    await p.carregarMais()
    await p.carregarMais()
    expect(p.itens).toEqual([1, 2, 3, 4, 5])
    expect(p.temMais).toBe(false)
    await p.carregarMais()
    expect(buscar).toHaveBeenCalledTimes(3)
  })

  it('guarda o erro e mantém o que já carregou; reiniciar descarta resposta atrasada', async () => {
    let falhar = false
    const p = new PaginadorCursor<number>(async () => {
      if (falhar) throw new ProblemaApi({ status: 500 })
      return pagina([1], 'c2', 3)
    })
    await p.carregarPrimeira()
    falhar = true
    await p.carregarMais()
    expect(p.erro?.status).toBe(500)
    expect(p.itens).toEqual([1])
    p.reiniciar()
    expect(p.itens).toEqual([])
    expect(p.carregado).toBe(false)
  })
})
