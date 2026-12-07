import { reactive } from 'vue'
import { aoSair } from '@/services/api'
import { paginadorAtendimentos } from '@/services/atendimentos'
import { listarEspecies, listarLocais } from '@/services/filtros'
import type { AddressRef } from '@/types/api'
import type { EspecieOpcao } from '@/types/painel'
import type { OpcaoUi } from '@/types/ui'
import { somarDias } from '@/utils/agenda'
import { hoje } from '@/utils/formatacao'

/** Períodos do filtro (padrão 7 dias, telas.md §3.11). O valor é o número de dias, contando hoje. */
export const PERIODOS_ATENDIMENTO: OpcaoUi[] = [
  { valor: '7', rotulo: 'Últimos 7 dias' },
  { valor: '30', rotulo: 'Últimos 30 dias' },
  { valor: '90', rotulo: 'Últimos 90 dias' },
]
export const PERIODO_PADRAO_ATENDIMENTO = '7'

export function periodoAtendimentoValido(v: unknown): string {
  return PERIODOS_ATENDIMENTO.some((o) => o.valor === v) ? (v as string) : PERIODO_PADRAO_ATENDIMENTO
}

/** Lista de atendimentos (E1) com filtros por período, local, espécie e "Com alertas". Singleton reativo. */
export class AtendimentosStore {
  private static inst: AtendimentosStore | null = null
  static get instancia(): AtendimentosStore {
    return (this.inst ??= new AtendimentosStore())
  }
  /** Só para testes. */
  static recriar(): AtendimentosStore {
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{
    periodo: string
    local: string
    especie: string
    comAlertas: boolean
    locais: AddressRef[]
    especies: EspecieOpcao[]
  }>({ periodo: PERIODO_PADRAO_ATENDIMENTO, local: '', especie: '', comAlertas: false, locais: [], especies: [] })

  readonly lista = reactive(
    paginadorAtendimentos(() => {
      const fim = hoje()
      const dias = Number(this.estado.periodo) || Number(PERIODO_PADRAO_ATENDIMENTO)
      return {
        from: somarDias(fim, -(dias - 1)),
        to: fim,
        addressId: this.estado.local || undefined,
        speciesId: this.estado.especie || undefined,
        hasAlerts: this.estado.comAlertas,
      }
    }),
  )

  private constructor() {
    aoSair(() => this.limpar())
  }

  limpar(): void {
    this.lista.reiniciar()
    Object.assign(this.estado, { periodo: PERIODO_PADRAO_ATENDIMENTO, local: '', especie: '', comAlertas: false, locais: [], especies: [] })
  }

  get temFiltroAtivo(): boolean {
    const e = this.estado
    return e.periodo !== PERIODO_PADRAO_ATENDIMENTO || !!e.local || !!e.especie || e.comAlertas
  }

  async iniciar(f: { periodo?: string; local?: string; especie?: string; comAlertas?: boolean }): Promise<void> {
    Object.assign(this.estado, { periodo: periodoAtendimentoValido(f.periodo), local: f.local ?? '', especie: f.especie ?? '', comAlertas: f.comAlertas ?? false })
    await Promise.all([this.lista.carregarPrimeira(), this.carregarOpcoes()])
  }

  private async carregarOpcoes(): Promise<void> {
    const [locais, especies] = await Promise.allSettled([listarLocais(), listarEspecies()])
    if (locais.status === 'fulfilled') this.estado.locais = locais.value
    if (especies.status === 'fulfilled') this.estado.especies = especies.value
  }

  async definirFiltros(f: { periodo?: string; local?: string; especie?: string; comAlertas?: boolean }): Promise<void> {
    if (f.periodo !== undefined) this.estado.periodo = periodoAtendimentoValido(f.periodo)
    if (f.local !== undefined) this.estado.local = f.local
    if (f.especie !== undefined) this.estado.especie = f.especie
    if (f.comAlertas !== undefined) this.estado.comAlertas = f.comAlertas
    await this.lista.carregarPrimeira()
  }

  async limparFiltros(): Promise<void> {
    await this.definirFiltros({ periodo: PERIODO_PADRAO_ATENDIMENTO, local: '', especie: '', comAlertas: false })
  }
}
