<template>
  <div class="historico">
    <GraficoPeso
      :serie="serie"
      :tipo="tipoSerie"
      :periodo="periodo"
      :carregando="carregandoSerie"
      :erro="erroSerie"
      @update:tipo="trocarTipo"
      @update:periodo="periodo = $event"
      @repetir="carregarSerie"
    />
    <LinhaDoTempo
      :itens="paginador ? paginador.itens : []"
      :filtro="filtro"
      :carregando="paginador ? paginador.carregando : true"
      :erro="erroTimeline"
      :tem-mais="paginador ? paginador.temMais : false"
      :restantes="paginador ? paginador.restantes : 0"
      :pode-corrigir="podeCorrigir"
      @update:filtro="trocarFiltro"
      @carregar="paginador && paginador.carregarMais()"
      @repetir="recarregarTimeline"
      @corrigir="abrirCorrecao"
    />

    <ModalCorrigirAfericao
      v-if="corrigindo"
      :medicao="corrigindo"
      :nome-animal="animal.name"
      :salvando="salvando"
      :erro="erroCorrecao"
      :limite="limiteCorrecao"
      @fechar="fecharCorrecao"
      @confirmar="salvarCorrecao"
    />
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import GraficoPeso from '@/components/animal/GraficoPeso.vue'
import LinhaDoTempo from '@/components/animal/LinhaDoTempo.vue'
import ModalCorrigirAfericao, { type PedidoCorrecao } from '@/components/animal/ModalCorrigirAfericao.vue'
import { ProblemaApi, mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { corrigirAfericao, obterSerie, paginadorLinhaDoTempo } from '@/services/registroClinico'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnimalDetail } from '@/types/animal'
import type { SeriesResponse, TimelineItem, TimelineMeasurement, TipoSerie } from '@/types/clinico'
import { extrairLimiteRigido, textoForaDaFaixa, type LimiteRigido } from '@/utils/afericao'
import type { PeriodoGrafico } from '@/utils/graficoSerie'
import { FILTROS_LINHA_DO_TEMPO } from '@/utils/linhaDoTempo'

/**
 * Aba "Histórico" (3A/3B): gráfico de evolução (H2) e linha do tempo por cursor (H1), com a correção de registro (R1).
 * Contêiner: chama os serviços; os componentes de baixo só recebem props e emitem eventos.
 */
@Component({ components: { GraficoPeso, LinhaDoTempo, ModalCorrigirAfericao }, emits: ['alertas-mudaram'] })
export default class AbaHistorico extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly layout = LayoutStore.instancia

  tipoSerie: TipoSerie = 'WEIGHT'
  periodo: PeriodoGrafico = '1a'
  serie: SeriesResponse | null = null
  carregandoSerie = false
  erroSerie = ''
  private pedidoSerie = 0

  filtro = 'todos'
  paginador: PaginadorCursor<TimelineItem> | null = null

  corrigindo: TimelineMeasurement | null = null
  salvando = false
  erroCorrecao = ''
  limiteCorrecao: LimiteRigido | null = null

  get erroTimeline(): string {
    return this.paginador?.erro ? mensagemDeErro(this.paginador.erro) : ''
  }

  created(): void {
    this.paginador = paginadorLinhaDoTempo(this.animal.id, () => ({ kinds: FILTROS_LINHA_DO_TEMPO.find((f) => f.valor === this.filtro)?.kinds ?? [] }))
    void this.paginador.carregarPrimeira()
    void this.carregarSerie()
  }

  async carregarSerie(): Promise<void> {
    const pedido = ++this.pedidoSerie
    this.carregandoSerie = true
    this.erroSerie = ''
    try {
      const s = await obterSerie(this.animal.id, this.tipoSerie)
      if (pedido === this.pedidoSerie) this.serie = s
    } catch (e) {
      if (pedido === this.pedidoSerie) this.erroSerie = mensagemDeErro(e)
    } finally {
      if (pedido === this.pedidoSerie) this.carregandoSerie = false
    }
  }

  trocarTipo(tipo: string): void {
    this.tipoSerie = tipo as TipoSerie
    this.serie = null
    void this.carregarSerie()
  }

  trocarFiltro(valor: string): void {
    this.filtro = valor
    void this.recarregarTimeline()
  }

  async recarregarTimeline(): Promise<void> {
    await this.paginador?.carregarPrimeira()
  }

  abrirCorrecao(m: TimelineMeasurement): void {
    this.corrigindo = m
    this.erroCorrecao = ''
    this.limiteCorrecao = null
  }

  fecharCorrecao(): void {
    if (this.salvando) return
    this.corrigindo = null
  }

  /** R1: corpo = a aferição original com o valor novo + `correctionReason`. O original fica preservado no servidor. */
  async salvarCorrecao(p: PedidoCorrecao): Promise<void> {
    const m = this.corrigindo
    if (!m || this.salvando) return
    this.salvando = true
    this.erroCorrecao = ''
    this.limiteCorrecao = null
    try {
      const resp = await corrigirAfericao(m.id, {
        numericValue: p.valor,
        unit: m.unit,
        method: m.method ?? undefined,
        details: m.details,
        context: m.context,
        eventAt: m.authorship.eventAt,
        correctionReason: p.motivo,
      })
      this.corrigindo = null
      const fora = textoForaDaFaixa(resp.measurement.referenceStatus, resp.measurement.reference)
      // Fora da faixa nunca bloqueia: o registro foi salvo, só avisamos.
      this.layout.mostrarAviso(fora ? `Correção salva. ${fora}. A versão original foi preservada.` : 'Correção salva. A versão original foi preservada.')
      await Promise.all([this.recarregarTimeline(), this.carregarSerie()])
      this.$emit('alertas-mudaram')
    } catch (e) {
      const limite = extrairLimiteRigido(e)
      if (limite) {
        this.limiteCorrecao = limite
        this.erroCorrecao = limite.mensagem
      } else {
        this.erroCorrecao = e instanceof ProblemaApi ? mensagemDeErro(e) : 'Não foi possível salvar a correção. Tente de novo.'
      }
    } finally {
      this.salvando = false
    }
  }
}
</script>

<style scoped>
.historico { display: flex; flex-direction: column; gap: var(--page-gap); min-width: 0; }
</style>
