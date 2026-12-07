import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { limparCatalogoLeve } from '@/services/filtros'
import { LayoutStore } from '@/stores/LayoutStore'
import { PainelStore } from '@/stores/PainelStore'
import { alerta, CATALOGO, pagina, painel, problema, simularApi, type Chamada } from './helpers/portal'

let layout: LayoutStore
beforeEach(() => {
  limparCatalogoLeve()
  layout = LayoutStore.instancia
  layout.limpar()
})
afterEach(() => vi.unstubAllGlobals())

/** API do painel com lista de alertas e respostas configuráveis para L4 a L6. */
function api(itens = [alerta({ id: 'a1' }), alerta({ id: 'a2', severity: 'CRITICAL' })], acao?: (c: Chamada) => unknown) {
  return simularApi((c) => {
    if (c.caminho.endsWith('/dashboard/today')) return painel()
    if (c.caminho.endsWith('/catalogs')) return CATALOGO
    if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c', name: 'Fazenda Sol', status: 'ACTIVE' }])
    if (c.caminho.endsWith('/alerts')) return pagina(itens)
    return acao?.(c)
  })
}

describe('PainelStore', () => {
  it('carrega resumo, 5 alertas por página da aba e as opções dos filtros', async () => {
    const { chamadas } = api()
    const s = PainelStore.recriar()
    await s.iniciar('e1', '')
    expect(s.estado.painel?.alerts.activeTotal).toBe(12)
    expect(s.alertas.itens).toHaveLength(2)
    expect(s.estado.locais.map((l) => l.name)).toEqual(['Fazenda Sol'])
    expect(s.estado.motivos.map((m) => m.code)).toEqual(['DR-01', 'DR-02', 'DR-99'])
    const lista = chamadas.find((c) => c.caminho.endsWith('/alerts'))!
    expect(lista.url.searchParams.get('tab')).toBe('ACTIVE')
    expect(lista.url.searchParams.get('limit')).toBe('5')
    expect(lista.url.searchParams.get('addressId')).toBe('e1')
    expect(chamadas.find((c) => c.caminho.endsWith('/dashboard/today'))!.url.searchParams.get('addressId')).toBe('e1')
  })

  it('trocar a aba recarrega os alertas com o novo tab', async () => {
    const { chamadas } = api()
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    await s.definirAba('RESOLVED')
    const tabs = chamadas.filter((c) => c.caminho.endsWith('/alerts')).map((c) => c.url.searchParams.get('tab'))
    expect(tabs).toEqual(['ACTIVE', 'RESOLVED'])
  })

  it('trocar o filtro recarrega resumo e alertas; filtro igual não faz nada', async () => {
    const { chamadas } = api()
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const antes = chamadas.length
    await s.definirFiltros('', '')
    expect(chamadas).toHaveLength(antes)
    await s.definirFiltros('', 's1')
    const novas = chamadas.slice(antes)
    expect(novas.map((c) => c.url.searchParams.get('speciesId'))).toEqual(['s1', 's1'])
  })

  it('reconhecer: muda o estado na hora, atualiza com a resposta, avisa e recarrega o resumo sem oferecer desfazer', async () => {
    let liberar!: () => void
    const espera = new Promise<void>((r) => (liberar = r))
    const { chamadas } = api(undefined, async (c) => {
      if (c.caminho.endsWith('/acknowledge')) {
        await espera
        return alerta({ id: 'a1', state: 'ACKNOWLEDGED', version: 2 })
      }
    })
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const promessa = s.reconhecer(s.alertas.itens[0])
    expect(s.alertas.itens[0].state).toBe('ACKNOWLEDGED') // otimista, antes da resposta
    expect(s.estado.emAcao).toContain('a1')
    liberar()
    expect(await promessa).toEqual({ ok: true })
    expect(s.alertas.itens[0].version).toBe(2)
    expect(s.estado.emAcao).toEqual([])
    expect(layout.estado.avisos.map((a) => [a.texto, a.rotuloAcao])).toEqual([['Alerta reconhecido.', null]])
    await flushPromises()
    expect(chamadas.filter((c) => c.caminho.endsWith('/dashboard/today')).length).toBeGreaterThanOrEqual(2)
    expect(chamadas.find((c) => c.caminho.endsWith('/acknowledge'))!.corpo).toEqual({ baseVersion: 1 })
  })

  it('reconhecer com falha volta ao estado anterior e avisa o erro', async () => {
    api(undefined, (c) => (c.caminho.endsWith('/acknowledge') ? problema(500, 'internal-error') : undefined))
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const r = await s.reconhecer(s.alertas.itens[0])
    expect(r.ok).toBe(false)
    expect(s.alertas.itens[0].state).toBe('OPEN')
    expect(layout.estado.avisos[0].texto).toContain('internal-error')
  })

  it('resolver remove a linha na hora e envia a observação; falha devolve a linha à mesma posição', async () => {
    let falhar = true
    const { chamadas } = api(undefined, (c) => {
      if (!c.caminho.endsWith('/resolve')) return undefined
      return falhar ? problema(500, 'internal-error') : alerta({ id: 'a1', state: 'RESOLVED' })
    })
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const total = s.alertas.totalCount
    const r1 = await s.resolver(s.alertas.itens[0], 'tratado no local')
    expect(r1.ok).toBe(false)
    expect(s.alertas.itens.map((a) => a.id)).toEqual(['a1', 'a2'])
    expect(s.alertas.totalCount).toBe(total)

    falhar = false
    const r2 = await s.resolver(s.alertas.itens[0], 'tratado no local')
    expect(r2.ok).toBe(true)
    expect(s.alertas.itens.map((a) => a.id)).toEqual(['a2'])
    expect(chamadas.filter((c) => c.caminho.endsWith('/resolve')).at(-1)!.corpo).toEqual({ note: 'tratado no local', baseVersion: 1 })
    expect(layout.estado.avisos.some((a) => a.texto === 'Alerta resolvido.')).toBe(true)
  })

  it('descartar envia motivo e observação, remove a linha e avisa; o erro não vira aviso (o modal mostra)', async () => {
    let falhar = true
    const { chamadas } = api(undefined, (c) => {
      if (!c.caminho.endsWith('/dismiss')) return undefined
      return falhar ? problema(422, 'validation-error') : alerta({ id: 'a2', state: 'DISMISSED' })
    })
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const alvo = s.alertas.itens[1]
    const r1 = await s.descartar(alvo, { reasonCode: 'DR-01', note: 'agitado' })
    expect(r1).toMatchObject({ ok: false, recarregado: false })
    expect(s.alertas.itens.map((a) => a.id)).toEqual(['a1', 'a2'])
    expect(layout.estado.avisos).toHaveLength(0)

    falhar = false
    expect((await s.descartar(alvo, { reasonCode: 'DR-01', note: 'agitado' })).ok).toBe(true)
    expect(s.alertas.itens.map((a) => a.id)).toEqual(['a1'])
    expect(chamadas.filter((c) => c.caminho.endsWith('/dismiss')).at(-1)!.corpo).toEqual({ reasonCode: 'DR-01', note: 'agitado', baseVersion: 1 })
    expect(layout.estado.avisos[0].texto).toBe('Alerta descartado.')
  })

  it('409 (outra pessoa já agiu) recarrega a lista em vez de restaurar a linha antiga', async () => {
    let itens = [alerta({ id: 'a1' })]
    const { chamadas } = simularApi((c) => {
      if (c.caminho.endsWith('/dashboard/today')) return painel()
      if (c.caminho.endsWith('/catalogs')) return CATALOGO
      if (c.caminho.endsWith('/addresses')) return pagina([])
      if (c.caminho.endsWith('/alerts')) return pagina(itens)
      if (c.caminho.endsWith('/acknowledge')) {
        itens = []
        return problema(409, 'invalid-alert-transition')
      }
    })
    const s = PainelStore.recriar()
    await s.iniciar('', '')
    const r = await s.reconhecer(s.alertas.itens[0])
    expect(r).toMatchObject({ ok: false, recarregado: true })
    await flushPromises()
    expect(s.alertas.itens).toHaveLength(0)
    expect(chamadas.filter((c) => c.caminho.endsWith('/alerts'))).toHaveLength(2)
  })
})
