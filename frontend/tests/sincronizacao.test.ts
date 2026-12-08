import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { limparCatalogoLeve } from '@/services/filtros'
import { agruparConflitos, ConflitosStore, corpoResolucao } from '@/stores/ConflitosStore'
import { LayoutStore } from '@/stores/LayoutStore'
import type { SyncConflictDto } from '@/types/conflito'
import SincronizacaoView from '@/views/sincronizacao/SincronizacaoView.vue'
import { autor, criarRoteadorDeTeste, entrarComo, pagina, problema, simularApi, type Chamada } from './helpers/portal'

function conflito(p: Partial<SyncConflictDto> = {}): SyncConflictDto {
  return {
    id: 'c1', kind: 'FIELD', entity: 'animal', entityId: 'an1', entityLabel: 'Pipoca (animal)', field: 'weight', fieldLabel: 'Peso',
    serverValue: 32.1, clientValue: 32.4, currentValue: 32.1, competingVersions: null,
    clientAuthor: autor('Dra. Helena Bortolini'), serverAuthor: autor('Dr. Marcos Lemos'), detectedAt: '2026-09-30T12:12:00Z', sourceDevice: 'APP_ANDROID',
    state: 'OPEN', resolution: null, resolvedValue: null, resolvedBy: null, resolvedAt: null, ...p,
  }
}

const DOIS_CAMPOS = [
  conflito({ id: 'c1' }),
  conflito({ id: 'c2', field: 'name', fieldLabel: 'Nome', serverValue: 'Pipoca', clientValue: 'Pipoquinha' }),
  conflito({ id: 'c3', entity: 'encounter', entityId: 'en1', entityLabel: 'Thor (atendimento)', field: 'notes', fieldLabel: 'Observações', serverValue: 'a', clientValue: 'b' }),
]

beforeEach(() => {
  limparCatalogoLeve()
  ConflitosStore.recriar()
  LayoutStore.instancia.limpar()
})
afterEach(() => vi.unstubAllGlobals())

describe('agrupamento e payload', () => {
  it('agrupa por registro mantendo a ordem do servidor e pega a data mais recente', () => {
    const g = agruparConflitos([...DOIS_CAMPOS, conflito({ id: 'c4', detectedAt: '2026-09-30T13:00:00Z' })])
    expect(g.map((x) => [x.chave, x.conflitos.map((c) => c.id)])).toEqual([['animal:an1', ['c1', 'c2', 'c4']], ['encounter:en1', ['c3']]])
    expect(g[0].detectedAt).toBe('2026-09-30T13:00:00Z')
  })
  it('corpo de S3 por tipo de escolha', () => {
    expect(corpoResolucao({ resolution: 'KEEP_SERVER' })).toEqual({ resolution: 'KEEP_SERVER' })
    expect(corpoResolucao({ resolution: 'USE_CLIENT' })).toEqual({ resolution: 'USE_CLIENT' })
    expect(corpoResolucao({ resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })).toEqual({ resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })
  })
})

function api(extra?: (c: Chamada) => unknown, abertos: SyncConflictDto[] = DOIS_CAMPOS) {
  let lista = abertos
  return simularApi((c) => {
    if (c.caminho.endsWith('/addresses')) return pagina([{ id: 'e1', companyId: 'c', name: 'Fazenda Sol', status: 'ACTIVE' }])
    if (c.caminho.endsWith('/sync-conflicts')) {
      return c.url.searchParams.get('state') === 'RESOLVED'
        ? pagina([conflito({ id: 'r1', state: 'RESOLVED', resolution: 'USE_CLIENT', resolvedValue: 32.4, resolvedBy: autor('Admin Carla', 'ADMIN'), resolvedAt: '2026-09-30T12:20:00Z' })])
        : pagina(lista)
    }
    const m = /\/sync-conflicts\/(.+)\/resolve$/.exec(c.caminho)
    if (m) {
      const r = extra?.(c)
      if (r !== undefined) return r
      lista = lista.filter((x) => x.id !== m[1])
      return conflito({ id: m[1], state: 'RESOLVED' })
    }
  })
}

describe('ConflitosStore', () => {
  it('só habilita resolver quando todos os campos do registro têm escolha e envia um S3 por campo', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api()
    const s = ConflitosStore.recriar()
    await s.iniciar()
    expect(s.grupos).toHaveLength(2)
    expect(s.estado.selecionado).toBe('animal:an1')
    const g = s.grupoSelecionado!
    expect(g.conflitos).toHaveLength(2)
    expect(s.grupoCompleto(g)).toBe(false)
    s.escolher('c1', { resolution: 'USE_CLIENT' })
    expect(s.grupoCompleto(g)).toBe(false)
    expect(await s.resolverGrupo(g)).toBe(false) // incompleto: nada enviado
    expect(chamadas.some((c) => c.metodo === 'POST')).toBe(false)

    s.escolher('c2', { resolution: 'KEEP_SERVER' })
    expect(await s.resolverGrupo(g)).toBe(true)
    const posts = chamadas.filter((c) => c.metodo === 'POST')
    expect(posts.map((c) => [c.caminho, c.corpo])).toEqual([
      ['/web/v1/sync-conflicts/c1/resolve', { resolution: 'USE_CLIENT' }],
      ['/web/v1/sync-conflicts/c2/resolve', { resolution: 'KEEP_SERVER' }],
    ])
    expect(s.grupos.map((x) => x.chave)).toEqual(['encounter:en1'])
    expect(s.estado.selecionado).toBe('encounter:en1')
    expect(LayoutStore.instancia.estado.avisos.map((a) => a.texto)).toEqual(['Conflitos resolvidos.'])
  })

  it('correção divergente envia CHOOSE_VERSION com o id da versão escolhida', async () => {
    entrarComo('VET')
    const div = conflito({
      id: 'cd', kind: 'DIVERGENT_CORRECTION', field: null, fieldLabel: null, entity: 'measurement', entityId: 'm1', entityLabel: 'Aferição de peso',
      competingVersions: [
        { id: 'v1', data: { numericValue: 32.1 }, author: autor('Dr. Marcos Lemos'), recordedAt: '2026-09-30T11:58:00Z', correctionReason: 'digitação' },
        { id: 'v2', data: { numericValue: 32.4 }, author: autor('Dra. Helena Bortolini'), recordedAt: '2026-09-30T12:12:00Z', correctionReason: 'balança recalibrada' },
      ],
    })
    const { chamadas } = api(undefined, [div])
    const s = ConflitosStore.recriar()
    await s.iniciar()
    s.escolher('cd', { resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })
    expect(await s.resolverGrupo(s.grupoSelecionado!)).toBe(true)
    expect(chamadas.find((c) => c.metodo === 'POST')!.corpo).toEqual({ resolution: 'CHOOSE_VERSION', chosenVersionId: 'v2' })
  })

  it('falha parcial mantém só o que falta, mostra a mensagem e não reenvia o que já foi resolvido', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api((c) => (c.caminho.includes('/c2/') ? problema(409, 'conflict-already-resolved') : undefined))
    const s = ConflitosStore.recriar()
    await s.iniciar()
    s.escolher('c1', { resolution: 'KEEP_SERVER' })
    s.escolher('c2', { resolution: 'USE_CLIENT' })
    expect(await s.resolverGrupo(s.grupoSelecionado!)).toBe(false)
    expect(s.estado.erro).toContain('já foi resolvido por outra pessoa')
    expect(s.estado.escolhas.c1).toBeUndefined()
    expect(s.estado.escolhas.c2).toEqual({ resolution: 'USE_CLIENT' })
    expect(chamadas.filter((c) => c.metodo === 'POST').map((c) => c.caminho)).toEqual(['/web/v1/sync-conflicts/c1/resolve', '/web/v1/sync-conflicts/c2/resolve'])
  })

  it('trocar de aba carrega os resolvidos; filtros vão para a consulta', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api()
    const s = ConflitosStore.recriar()
    await s.iniciar()
    await s.definirAba('RESOLVED')
    expect(s.grupos[0].conflitos[0].state).toBe('RESOLVED')
    await s.definirFiltros({ entidade: 'animal', dispositivo: 'APP_IOS' })
    const ultima = chamadas.filter((c) => c.caminho.endsWith('/sync-conflicts')).at(-1)!
    expect(ultima.url.searchParams.get('state')).toBe('RESOLVED')
    expect(ultima.url.searchParams.get('entity')).toBe('animal')
    expect(ultima.url.searchParams.get('sourceDevice')).toBe('APP_IOS')
  })
})

describe('SincronizacaoView', () => {
  let w: VueWrapper | null = null
  afterEach(() => {
    w?.unmount()
    w = null
    document.body.innerHTML = ''
  })

  async function montar() {
    const router = await criarRoteadorDeTeste('/sincronizacao')
    w = mount(SincronizacaoView, { global: { plugins: [router] }, attachTo: document.body })
    await flushPromises()
  }
  const botao = (rotulo: string) => w!.findAll('button').find((b) => b.text() === rotulo)!

  it('lista registros com "N campos divergentes", selo Conflito (texto) e detalhe lado a lado', async () => {
    entrarComo('ADMIN')
    api()
    await montar()
    const t = w!.text()
    expect(t).toContain('3 conflitos aguardando revisão') // total de campos em conflito
    expect(t).toContain('Em aberto (3)')
    expect(t).toContain('Pipoca (animal)')
    expect(t).toContain('2 campos divergentes')
    expect(t).toContain('1 campo divergente')
    expect(t).toContain('Conflito')
    expect(w!.find('[aria-current="true"]').text()).toContain('Pipoca (animal)')
    // comparação servidor × dispositivo
    const tabela = w!.find('table.comparacao')
    expect(tabela.text()).toContain('Servidor')
    expect(tabela.text()).toContain('Dispositivo')
    expect(tabela.text()).toContain('32,1')
    expect(tabela.text()).toContain('32,4')
    expect(tabela.text()).toContain('Dr. Marcos Lemos')
    expect(tabela.text()).toContain('Dra. Helena Bortolini')
    expect(tabela.text()).toContain('App Android')
    expect(t).toContain('O valor não escolhido fica preservado no histórico e na auditoria.')
  })

  it('"Resolver conflito" fica desabilitado até todos os campos terem escolha; a escolha mostra "Selecionado" e envia o payload', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api()
    await montar()
    expect(botao('Resolver conflito').attributes('aria-disabled')).toBe('true')
    const radios = w!.findAll('input[type="radio"]')
    expect(radios).toHaveLength(4) // 2 campos x 2 opções
    expect(w!.text()).not.toContain('Selecionado')

    await radios[1].setValue(true) // campo 1: valor do dispositivo
    expect(w!.text()).toContain('Selecionado') // texto + ícone, não só a borda
    expect(botao('Resolver conflito').attributes('aria-disabled')).toBe('true')
    await radios[2].setValue(true) // campo 2: valor do servidor
    expect(botao('Resolver conflito').attributes('aria-disabled')).toBeUndefined()

    await botao('Resolver conflito').trigger('click')
    await flushPromises()
    expect(chamadas.filter((c) => c.metodo === 'POST').map((c) => [c.caminho, c.corpo])).toEqual([
      ['/web/v1/sync-conflicts/c1/resolve', { resolution: 'USE_CLIENT' }],
      ['/web/v1/sync-conflicts/c2/resolve', { resolution: 'KEEP_SERVER' }],
    ])
    expect(w!.text()).not.toContain('Pipoca (animal)')
    expect(w!.text()).toContain('Thor (atendimento)')
  })

  it('aba Resolvidos mostra o desfecho em texto, sem opções de escolha', async () => {
    entrarComo('ADMIN')
    api()
    await montar()
    await w!.findAll('[role="tab"]').find((b) => b.text() === 'Resolvidos')!.trigger('click')
    await flushPromises()
    const t = w!.text()
    expect(t).toContain('Valor escolhido: dispositivo (32,4)')
    expect(t).toContain('Resolvido por Admin Carla')
    expect(w!.findAll('input[type="radio"]')).toHaveLength(0)
    expect(w!.text()).not.toContain('Resolver conflito')
  })

  it('sem conflitos mostra o estado vazio e o indicador "Tudo sincronizado"', async () => {
    entrarComo('VET')
    api(undefined, [])
    await montar()
    expect(w!.text()).toContain('Nenhum conflito em aberto. Tudo sincronizado.')
    expect(w!.text()).toContain('Tudo sincronizado')
  })

  it('erro de concorrência oferece "Atualizar" e recarrega a lista', async () => {
    entrarComo('ADMIN')
    const { chamadas } = api((c) => (c.caminho.includes('/c1/') ? problema(409, 'conflict-already-resolved') : undefined))
    await montar()
    const radios = w!.findAll('input[type="radio"]')
    await radios[0].setValue(true)
    await radios[2].setValue(true)
    await botao('Resolver conflito').trigger('click')
    await flushPromises()
    expect(w!.find('[role="alert"]').text()).toContain('já foi resolvido por outra pessoa')
    const antes = chamadas.filter((c) => c.caminho.endsWith('/sync-conflicts')).length
    await botao('Atualizar').trigger('click')
    await flushPromises()
    expect(chamadas.filter((c) => c.caminho.endsWith('/sync-conflicts')).length).toBeGreaterThan(antes)
    expect(w!.find('[role="alert"]').exists()).toBe(false)
  })

  it('em telas estreitas: selecionar abre o detalhe e "Voltar" retorna à lista', async () => {
    entrarComo('ADMIN')
    api()
    await montar()
    expect(w!.find('.layout').classes()).not.toContain('detalhe-aberto')
    await w!.findAll('button.item')[1].trigger('click')
    expect(w!.find('.layout').classes()).toContain('detalhe-aberto')
    expect(w!.text()).toContain('Observações')
    await botao('Voltar').trigger('click')
    expect(w!.find('.layout').classes()).not.toContain('detalhe-aberto')
  })
})
