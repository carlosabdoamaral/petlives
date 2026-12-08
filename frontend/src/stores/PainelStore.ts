import { reactive } from 'vue'
import { aoSair, mensagemDeErro, ProblemaApi } from '@/services/api'
import { descartarAlerta, paginadorAlertas, reconhecerAlerta, resolverAlerta } from '@/services/alertas'
import { listarEspecies, listarLocais, listarMotivosDescarte } from '@/services/filtros'
import { obterPainelHoje } from '@/services/painel'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AddressRef } from '@/types/api'
import type { AbaAlertas, AlertDto, DadosDescarte, MotivoDescarte } from '@/types/alertaDto'
import type { DashboardTodayResponse, EspecieOpcao } from '@/types/painel'

/** Itens por página da lista de alertas do painel (contratos §8.2: `tab=ACTIVE&limit=5`). */
export const LIMITE_ALERTAS_PAINEL = 5

/** Resultado de uma ação sobre alerta. Em falha, `recarregado` indica que a lista foi recarregada (estado antigo no servidor). */
export type ResultadoAcao = { ok: true } | { ok: false; mensagem: string; recarregado: boolean }

/**
 * Estado do Painel "Hoje" (singleton reativo, sem Pinia): filtros Local/Espécie, resumo (B1), Central de alertas (L2)
 * e as ações Reconhecer, Resolver e Descartar com interface otimista: a linha muda na hora e volta ao estado anterior
 * se o servidor recusar. A API de alertas não tem "desfazer"; por isso o aviso de sucesso não oferece essa ação.
 */
export class PainelStore {
  private static inst: PainelStore | null = null
  static get instancia(): PainelStore {
    return (this.inst ??= new PainelStore())
  }
  /** Só para testes. */
  static recriar(): PainelStore {
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{
    local: string
    especie: string
    aba: AbaAlertas
    painel: DashboardTodayResponse | null
    carregandoPainel: boolean
    erroPainel: ProblemaApi | null
    locais: AddressRef[]
    especies: EspecieOpcao[]
    motivos: MotivoDescarte[]
    /** Ids de alertas com ação em andamento (botões desabilitados). */
    emAcao: string[]
  }>({ local: '', especie: '', aba: 'ACTIVE', painel: null, carregandoPainel: false, erroPainel: null, locais: [], especies: [], motivos: [], emAcao: [] })

  readonly alertas = reactive(
    paginadorAlertas(() => ({
      tab: this.estado.aba,
      addressId: this.estado.local || undefined,
      speciesId: this.estado.especie || undefined,
      limit: LIMITE_ALERTAS_PAINEL,
    })),
  )

  private versaoPainel = 0
  /** Muda a cada recarga da lista; respostas de ações antigas não mexem numa lista nova. */
  private geracaoAlertas = 0
  private layout = LayoutStore.instancia

  private constructor() {
    aoSair(() => this.limpar())
  }

  limpar(): void {
    this.versaoPainel++
    this.geracaoAlertas++
    this.alertas.reiniciar()
    Object.assign(this.estado, { local: '', especie: '', aba: 'ACTIVE', painel: null, carregandoPainel: false, erroPainel: null, locais: [], especies: [], motivos: [], emAcao: [] })
  }

  // ------------------------------------------------------------ carga

  /** Define os filtros (vindos da URL) e carrega resumo e alertas. */
  async iniciar(local: string, especie: string): Promise<void> {
    this.estado.local = local
    this.estado.especie = especie
    await Promise.all([this.carregarPainel(), this.carregarAlertas(), this.carregarOpcoes()])
  }

  /** Muda Local/Espécie e recarrega. Sem efeito se nada mudou. */
  async definirFiltros(local: string, especie: string): Promise<void> {
    if (local === this.estado.local && especie === this.estado.especie) return
    this.estado.local = local
    this.estado.especie = especie
    await Promise.all([this.carregarPainel(), this.carregarAlertas()])
  }

  async definirAba(aba: AbaAlertas): Promise<void> {
    if (aba === this.estado.aba) return
    this.estado.aba = aba
    await this.carregarAlertas()
  }

  /** `silencioso` atualiza sem esqueleto de carregamento e sem apagar o resumo em caso de erro. */
  async carregarPainel(silencioso = false): Promise<void> {
    const v = ++this.versaoPainel
    if (!silencioso) {
      this.estado.carregandoPainel = true
      this.estado.erroPainel = null
    }
    try {
      const r = await obterPainelHoje({ addressId: this.estado.local || undefined, speciesId: this.estado.especie || undefined })
      if (v !== this.versaoPainel) return
      // Corpo fora do contrato B1 vira erro de tela, nunca quebra a renderização.
      if (!r?.animals || !r.alerts || !r.encounters || !r.feeding) throw new ProblemaApi({ status: 0 })
      this.estado.painel = r
      this.estado.erroPainel = null
    } catch (e) {
      if (v !== this.versaoPainel) return
      if (!silencioso) this.estado.erroPainel = e instanceof ProblemaApi ? e : new ProblemaApi({ status: 0 })
    } finally {
      if (v === this.versaoPainel) this.estado.carregandoPainel = false
    }
  }

  async carregarAlertas(): Promise<void> {
    this.geracaoAlertas++
    await this.alertas.carregarPrimeira()
  }

  /** Locais, espécies e motivos de descarte. Falha numa opção não derruba o painel: o filtro só fica sem opções. */
  async carregarOpcoes(): Promise<void> {
    const [locais, especies, motivos] = await Promise.allSettled([listarLocais(), listarEspecies(), listarMotivosDescarte()])
    if (locais.status === 'fulfilled') this.estado.locais = locais.value
    if (especies.status === 'fulfilled') this.estado.especies = especies.value
    if (motivos.status === 'fulfilled') this.estado.motivos = motivos.value
  }

  /** Garante os motivos de descarte antes de abrir o modal (tenta de novo se a primeira carga falhou). */
  async garantirMotivos(): Promise<boolean> {
    if (this.estado.motivos.length > 0) return true
    try {
      this.estado.motivos = await listarMotivosDescarte()
    } catch {
      return false
    }
    return this.estado.motivos.length > 0
  }

  // ------------------------------------------------------------ ações

  reconhecer(alerta: AlertDto): Promise<ResultadoAcao> {
    return this.executar(alerta, 'atualizar', 'ACKNOWLEDGED', () => reconhecerAlerta(alerta.id, alerta.version), 'Alerta reconhecido.', false)
  }

  resolver(alerta: AlertDto, nota?: string): Promise<ResultadoAcao> {
    return this.executar(alerta, 'remover', 'RESOLVED', () => resolverAlerta(alerta.id, nota, alerta.version), 'Alerta resolvido.', false)
  }

  /** O modal de descarte mostra o erro; só 409 fecha o modal (a lista é recarregada). */
  descartar(alerta: AlertDto, dados: DadosDescarte): Promise<ResultadoAcao> {
    return this.executar(alerta, 'remover', 'DISMISSED', () => descartarAlerta(alerta.id, dados.reasonCode, dados.note, alerta.version), 'Alerta descartado.', true)
  }

  private async executar(
    alerta: AlertDto,
    modo: 'atualizar' | 'remover',
    novoEstado: AlertDto['state'],
    chamar: () => Promise<AlertDto>,
    aviso: string,
    errosNoModal: boolean,
  ): Promise<ResultadoAcao> {
    if (this.estado.emAcao.includes(alerta.id)) return { ok: false, mensagem: 'Já existe uma ação em andamento para este alerta.', recarregado: false }
    const geracao = this.geracaoAlertas
    const itens = this.alertas.itens
    const indice = itens.findIndex((a) => a.id === alerta.id)
    const anterior: AlertDto | null = indice >= 0 ? { ...itens[indice] } : null

    // Interface otimista.
    if (indice >= 0) {
      if (modo === 'remover') {
        itens.splice(indice, 1)
        this.alertas.totalCount = Math.max(this.alertas.totalCount - 1, 0)
      } else {
        itens[indice] = { ...itens[indice], state: novoEstado }
      }
    }
    this.estado.emAcao.push(alerta.id)

    try {
      const atualizado = await chamar()
      if (geracao === this.geracaoAlertas && modo === 'atualizar') {
        const i = this.alertas.itens.findIndex((a) => a.id === alerta.id)
        if (i >= 0) this.alertas.itens[i] = atualizado
      }
      this.layout.mostrarAviso(aviso)
      void this.carregarPainel(true)
      return { ok: true }
    } catch (e) {
      const mensagem = mensagemDeErro(e)
      const conflito = e instanceof ProblemaApi && e.status === 409
      if (conflito) {
        // Estado mudou no servidor (outra pessoa agiu): a lista volta a refletir a verdade.
        void this.carregarAlertas()
        void this.carregarPainel(true)
      } else if (geracao === this.geracaoAlertas && anterior) {
        this.reverter(anterior, modo, indice)
      }
      if (!errosNoModal || conflito) this.layout.mostrarAviso(mensagem)
      return { ok: false, mensagem, recarregado: conflito }
    } finally {
      this.estado.emAcao = this.estado.emAcao.filter((id) => id !== alerta.id)
    }
  }

  private reverter(anterior: AlertDto, modo: 'atualizar' | 'remover', indice: number): void {
    const itens = this.alertas.itens
    if (modo === 'remover') {
      itens.splice(Math.min(indice, itens.length), 0, anterior)
      this.alertas.totalCount += 1
      return
    }
    const i = itens.findIndex((a) => a.id === anterior.id)
    if (i >= 0) itens[i] = anterior
  }
}
