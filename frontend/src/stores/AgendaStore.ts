import { reactive } from 'vue'
import { aoSair, ProblemaApi } from '@/services/api'
import { paginadorExecucoesPendentes, paginadorPartos, paginadorVacinas } from '@/services/agenda'
import { obterAderencia } from '@/services/planoAlimentar'
import { listarEspecies, listarLocais } from '@/services/filtros'
import type { AdherenceResponse } from '@/types/agenda'
import type { AddressRef } from '@/types/api'
import type { EspecieOpcao } from '@/types/painel'
import type { OpcaoUi } from '@/types/ui'
import { somarDias } from '@/utils/agenda'
import { hoje } from '@/utils/formatacao'

export type AbaAgenda = 'sanitaria' | 'reprodutiva' | 'alimentar'
export const ABAS_AGENDA: readonly AbaAgenda[] = ['sanitaria', 'reprodutiva', 'alimentar']

/** Períodos por aba: dias à frente para vacinas e partos; hoje ou últimos 7 dias para o plano alimentar (F8, máx. 7 dias). */
export const PERIODOS: Record<AbaAgenda, { opcoes: OpcaoUi[]; padrao: string }> = {
  sanitaria: { opcoes: [{ valor: '30', rotulo: 'Próximos 30 dias' }, { valor: '60', rotulo: 'Próximos 60 dias' }, { valor: '90', rotulo: 'Próximos 90 dias' }], padrao: '30' },
  reprodutiva: { opcoes: [{ valor: '30', rotulo: 'Próximos 30 dias' }, { valor: '60', rotulo: 'Próximos 60 dias' }, { valor: '90', rotulo: 'Próximos 90 dias' }], padrao: '60' },
  alimentar: { opcoes: [{ valor: 'hoje', rotulo: 'Hoje' }, { valor: '7d', rotulo: 'Últimos 7 dias' }], padrao: 'hoje' },
}

export function abaValida(v: unknown): AbaAgenda {
  return ABAS_AGENDA.includes(v as AbaAgenda) ? (v as AbaAgenda) : 'sanitaria'
}
export function periodoValido(aba: AbaAgenda, v: unknown): string {
  return PERIODOS[aba].opcoes.some((o) => o.valor === v) ? (v as string) : PERIODOS[aba].padrao
}

/**
 * Agenda (singleton reativo): filtros, aba e listas por cursor de cada aba. Cada aba só carrega quando é aberta;
 * mudar um filtro recarrega a aba atual e marca as outras para recarregar quando forem abertas.
 */
export class AgendaStore {
  private static inst: AgendaStore | null = null
  static get instancia(): AgendaStore {
    return (this.inst ??= new AgendaStore())
  }
  /** Só para testes. */
  static recriar(): AgendaStore {
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{
    aba: AbaAgenda
    local: string
    especie: string
    periodo: string
    locais: AddressRef[]
    especies: EspecieOpcao[]
    aderencia: AdherenceResponse | null
    carregandoAderencia: boolean
    erroAderencia: ProblemaApi | null
  }>({ aba: 'sanitaria', local: '', especie: '', periodo: '30', locais: [], especies: [], aderencia: null, carregandoAderencia: false, erroAderencia: null })

  readonly vencidas = reactive(paginadorVacinas('OVERDUE', () => this.base()))
  readonly aVencer = reactive(paginadorVacinas('DUE_SOON', () => ({ ...this.base(), horizonDays: Number(this.estado.periodo) || undefined })))
  readonly partos = reactive(paginadorPartos(() => ({ ...this.base(), horizonDays: Number(this.estado.periodo) || undefined })))
  readonly pendentes = reactive(paginadorExecucoesPendentes(() => ({ ...this.base(), ...this.janelaAlimentar() })))

  private versaoAderencia = 0

  private constructor() {
    aoSair(() => this.limpar())
  }

  private base(): { addressId?: string; speciesId?: string } {
    return { addressId: this.estado.local || undefined, speciesId: this.estado.especie || undefined }
  }
  private janelaAlimentar(): { from: string; to: string } {
    const fim = hoje()
    return { from: this.estado.periodo === '7d' ? somarDias(fim, -6) : fim, to: fim }
  }

  limpar(): void {
    this.vencidas.reiniciar()
    this.aVencer.reiniciar()
    this.partos.reiniciar()
    this.pendentes.reiniciar()
    this.versaoAderencia++
    Object.assign(this.estado, { aba: 'sanitaria', local: '', especie: '', periodo: '30', locais: [], especies: [], aderencia: null, carregandoAderencia: false, erroAderencia: null })
  }

  // ------------------------------------------------------------ leitura

  /** Código da espécie filtrada (a aderência por animal é filtrada no cliente: F7 não recebe `speciesId`). */
  get codigoEspecie(): string {
    return this.estado.especies.find((e) => e.id === this.estado.especie)?.code ?? ''
  }
  get aderenciaPorAnimal(): NonNullable<AdherenceResponse['byAnimal']> {
    const lista = this.estado.aderencia?.byAnimal ?? []
    const cod = this.codigoEspecie
    return cod ? lista.filter((a) => a.animal.speciesCode === cod) : lista
  }

  // ------------------------------------------------------------ carga

  async iniciar(aba: AbaAgenda, local: string, especie: string, periodo: string): Promise<void> {
    Object.assign(this.estado, { aba, local, especie, periodo: periodoValido(aba, periodo) })
    this.invalidar()
    await Promise.all([this.carregarAba(), this.carregarOpcoes()])
  }

  private async carregarOpcoes(): Promise<void> {
    const [locais, especies] = await Promise.allSettled([listarLocais(), listarEspecies()])
    if (locais.status === 'fulfilled') this.estado.locais = locais.value
    if (especies.status === 'fulfilled') this.estado.especies = especies.value
  }

  /** Marca todas as listas como não carregadas (a aba atual é recarregada por quem chama). */
  private invalidar(): void {
    this.vencidas.reiniciar()
    this.aVencer.reiniciar()
    this.partos.reiniciar()
    this.pendentes.reiniciar()
    this.estado.aderencia = null
    this.estado.erroAderencia = null
  }

  /** Carrega a aba atual se ainda não foi carregada com os filtros atuais. */
  async carregarAba(forcar = false): Promise<void> {
    const e = this.estado
    if (e.aba === 'sanitaria') {
      await Promise.all([this.carregarSeNecessario(this.vencidas, forcar), this.carregarSeNecessario(this.aVencer, forcar)])
    } else if (e.aba === 'reprodutiva') {
      await this.carregarSeNecessario(this.partos, forcar)
    } else {
      await Promise.all([this.carregarSeNecessario(this.pendentes, forcar), this.carregarAderencia(forcar)])
    }
  }

  private async carregarSeNecessario(p: { carregado: boolean; carregando: boolean; carregarPrimeira: () => Promise<void> }, forcar: boolean): Promise<void> {
    if (!forcar && (p.carregado || p.carregando)) return
    await p.carregarPrimeira()
  }

  private async carregarAderencia(forcar: boolean): Promise<void> {
    if (!forcar && (this.estado.aderencia || this.estado.carregandoAderencia)) return
    const v = ++this.versaoAderencia
    this.estado.carregandoAderencia = true
    this.estado.erroAderencia = null
    try {
      const fim = hoje()
      const r = await obterAderencia({ addressId: this.estado.local || undefined, from: somarDias(fim, -6), to: fim })
      if (v !== this.versaoAderencia) return
      this.estado.aderencia = r
    } catch (e) {
      if (v !== this.versaoAderencia) return
      this.estado.erroAderencia = e instanceof ProblemaApi ? e : new ProblemaApi({ status: 0 })
    } finally {
      if (v === this.versaoAderencia) this.estado.carregandoAderencia = false
    }
  }

  async definirAba(aba: AbaAgenda): Promise<void> {
    if (aba === this.estado.aba) return
    this.estado.aba = aba
    this.estado.periodo = PERIODOS[aba].padrao
    // O período muda de significado entre abas: as listas dependentes dele recarregam.
    this.aVencer.reiniciar()
    this.partos.reiniciar()
    this.pendentes.reiniciar()
    await this.carregarAba()
  }

  async definirFiltros(f: { local?: string; especie?: string; periodo?: string }): Promise<void> {
    if (f.local !== undefined) this.estado.local = f.local
    if (f.especie !== undefined) this.estado.especie = f.especie
    if (f.periodo !== undefined) this.estado.periodo = periodoValido(this.estado.aba, f.periodo)
    this.invalidar()
    await this.carregarAba()
  }
}
