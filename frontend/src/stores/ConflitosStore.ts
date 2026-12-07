import { reactive } from 'vue'
import { aoSair, mensagemDeErro, ProblemaApi } from '@/services/api'
import { paginadorConflitos, resolverConflito } from '@/services/conflitos'
import { listarLocais } from '@/services/filtros'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AddressRef } from '@/types/api'
import type { EscolhaConflito, EstadoConflito, GrupoConflito, SyncConflictDto, SyncConflictResolveRequest } from '@/types/conflito'

/** Agrupa conflitos do mesmo registro (`entity` + `entityId`) mantendo a ordem do servidor. */
export function agruparConflitos(itens: readonly SyncConflictDto[]): GrupoConflito[] {
  const mapa = new Map<string, GrupoConflito>()
  for (const c of itens) {
    const chave = `${c.entity}:${c.entityId}`
    const g = mapa.get(chave)
    if (g) {
      g.conflitos.push(c)
      if (c.detectedAt > g.detectedAt) g.detectedAt = c.detectedAt
    } else {
      mapa.set(chave, { chave, entity: c.entity, entityId: c.entityId, entityLabel: c.entityLabel, conflitos: [c], clientAuthor: c.clientAuthor, sourceDevice: c.sourceDevice, detectedAt: c.detectedAt })
    }
  }
  return [...mapa.values()]
}

/** Corpo de S3 para uma escolha. */
export function corpoResolucao(e: EscolhaConflito): SyncConflictResolveRequest {
  return e.resolution === 'CHOOSE_VERSION' ? { resolution: 'CHOOSE_VERSION', chosenVersionId: e.chosenVersionId } : { resolution: e.resolution }
}

/**
 * Central de conflitos de sincronização (singleton reativo). Escolhas por conflito ficam aqui até "Resolver conflito",
 * que envia um S3 por campo do registro. O valor não escolhido fica preservado no histórico (garantia do servidor).
 */
export class ConflitosStore {
  private static inst: ConflitosStore | null = null
  static get instancia(): ConflitosStore {
    return (this.inst ??= new ConflitosStore())
  }
  /** Só para testes. */
  static recriar(): ConflitosStore {
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{
    aba: EstadoConflito
    entidade: string
    local: string
    dispositivo: string
    selecionado: string | null
    escolhas: Record<string, EscolhaConflito>
    resolvendo: boolean
    erro: string
    locais: AddressRef[]
  }>({ aba: 'OPEN', entidade: '', local: '', dispositivo: '', selecionado: null, escolhas: {}, resolvendo: false, erro: '', locais: [] })

  readonly abertos = reactive(paginadorConflitos(() => this.filtros('OPEN')))
  readonly resolvidos = reactive(paginadorConflitos(() => this.filtros('RESOLVED')))

  private layout = LayoutStore.instancia

  private constructor() {
    aoSair(() => this.limpar())
  }

  private filtros(state: EstadoConflito) {
    return {
      state,
      entity: this.estado.entidade || undefined,
      addressId: this.estado.local || undefined,
      sourceDevice: this.estado.dispositivo || undefined,
    }
  }

  limpar(): void {
    this.abertos.reiniciar()
    this.resolvidos.reiniciar()
    Object.assign(this.estado, { aba: 'OPEN', entidade: '', local: '', dispositivo: '', selecionado: null, escolhas: {}, resolvendo: false, erro: '', locais: [] })
  }

  // ------------------------------------------------------------ leitura

  get paginador() {
    return this.estado.aba === 'OPEN' ? this.abertos : this.resolvidos
  }
  get grupos(): GrupoConflito[] {
    return agruparConflitos(this.paginador.itens)
  }
  get grupoSelecionado(): GrupoConflito | null {
    return this.grupos.find((g) => g.chave === this.estado.selecionado) ?? null
  }
  /** Conflitos em aberto no filtro atual; antes da primeira carga usa o contador de `/me`. */
  get totalAbertos(): number {
    return this.abertos.carregado ? this.abertos.totalCount : SessaoStore.instancia.conflitosAbertos
  }
  /** Todos os campos do grupo têm escolha. */
  grupoCompleto(g: GrupoConflito | null): boolean {
    return !!g && g.conflitos.length > 0 && g.conflitos.every((c) => this.estado.escolhas[c.id] !== undefined)
  }

  // ------------------------------------------------------------ carga

  async iniciar(): Promise<void> {
    await Promise.all([this.carregar(), this.carregarLocais()])
  }

  async carregar(): Promise<void> {
    this.estado.erro = ''
    await this.paginador.carregarPrimeira()
    this.ajustarSelecao()
  }

  async carregarMais(): Promise<void> {
    await this.paginador.carregarMais()
    this.ajustarSelecao()
  }

  private async carregarLocais(): Promise<void> {
    try {
      this.estado.locais = await listarLocais()
    } catch {
      /* o filtro fica sem opções */
    }
  }

  async definirAba(aba: EstadoConflito): Promise<void> {
    if (aba === this.estado.aba) return
    this.estado.aba = aba
    this.estado.selecionado = null
    await this.carregar()
  }

  async definirFiltros(f: { entidade?: string; local?: string; dispositivo?: string }): Promise<void> {
    if (f.entidade !== undefined) this.estado.entidade = f.entidade
    if (f.local !== undefined) this.estado.local = f.local
    if (f.dispositivo !== undefined) this.estado.dispositivo = f.dispositivo
    this.estado.selecionado = null
    // Os dois paginadores dependem dos mesmos filtros: o da outra aba recarrega quando for aberto.
    if (this.estado.aba === 'OPEN') this.resolvidos.reiniciar()
    else this.abertos.reiniciar()
    await this.carregar()
  }

  /** Mantém a seleção só se o grupo ainda existe; sem seleção escolhe o primeiro. */
  private ajustarSelecao(): void {
    const g = this.grupos
    if (!g.some((x) => x.chave === this.estado.selecionado)) this.estado.selecionado = g[0]?.chave ?? null
  }

  selecionar(chave: string | null): void {
    this.estado.selecionado = chave
    this.estado.erro = ''
  }

  // ------------------------------------------------------------ resolução

  escolher(conflitoId: string, escolha: EscolhaConflito): void {
    this.estado.escolhas = { ...this.estado.escolhas, [conflitoId]: escolha }
  }

  /**
   * Resolve todos os campos do grupo, um S3 por conflito. Devolve true se todos foram resolvidos.
   * Em falha parcial, o que foi resolvido sai da lista e o restante continua com a escolha feita.
   */
  async resolverGrupo(g: GrupoConflito): Promise<boolean> {
    if (this.estado.resolvendo || !this.grupoCompleto(g)) return false
    this.estado.resolvendo = true
    this.estado.erro = ''
    const resolvidos: string[] = []
    let falha: unknown = null
    try {
      for (const c of g.conflitos) {
        try {
          await resolverConflito(c.id, corpoResolucao(this.estado.escolhas[c.id]))
          resolvidos.push(c.id)
        } catch (e) {
          falha = e
          break
        }
      }
    } finally {
      this.estado.resolvendo = false
    }

    const restantes = { ...this.estado.escolhas }
    for (const id of resolvidos) delete restantes[id]
    this.estado.escolhas = restantes

    if (resolvidos.length > 0 || falha) await this.atualizarListaAposAcao()

    if (!falha) {
      this.layout.mostrarAviso(g.conflitos.length === 1 ? 'Conflito resolvido.' : 'Conflitos resolvidos.')
      return true
    }
    this.estado.erro =
      falha instanceof ProblemaApi && falha.slug === 'conflict-already-resolved'
        ? 'Este conflito já foi resolvido por outra pessoa. Atualize a lista para ver o resultado.'
        : mensagemDeErro(falha)
    return false
  }

  /** "Atualizar" depois de erro de concorrência. */
  async atualizar(): Promise<void> {
    await this.atualizarListaAposAcao()
  }

  private async atualizarListaAposAcao(): Promise<void> {
    await this.carregar()
    await SessaoStore.instancia.atualizarUsuario()
  }
}
