<template>
  <Cartao :titulo="titulo">
    <template #acoes>
      <div v-if="atual" class="atual">
        <span class="atual-valor display tabular">{{ valorAtual }}</span>
        <span class="atual-apoio">{{ apoioAtual }}</span>
      </div>
    </template>

    <div class="controles">
      <ControleSegmentado :model-value="tipo" :opcoes="opcoesTipo" rotulo="Métrica do gráfico" :compacto="true" @update:model-value="$emit('update:tipo', $event)" />
      <ControleSegmentado :model-value="periodo" :opcoes="opcoesPeriodo" rotulo="Período do gráfico" :compacto="true" @update:model-value="$emit('update:periodo', $event)" />
    </div>
    <p class="legenda">{{ legenda }}</p>

    <Carregando v-if="carregando && !serieCarregada" :quantidade="3" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="$emit('repetir')" />
    <EstadoVazio v-else-if="calculo.vazio" :titulo="`Ainda não há ${nomeMetrica} registrado.`" apoio="Os valores aparecem aqui depois do primeiro atendimento." icone="history" />
    <template v-else>
      <svg class="grafico" :viewBox="`0 0 ${largura} ${altura}`" role="img" :aria-labelledby="`${idBase}-t ${idBase}-d`" preserveAspectRatio="xMidYMid meet">
        <title :id="`${idBase}-t`">{{ titulo }}</title>
        <desc :id="`${idBase}-d`">{{ descricao }}</desc>
        <g class="grade" aria-hidden="true">
          <g v-for="(t, i) in calculo.ticksY" :key="`y${i}`">
            <line :x1="calculo.area.x0" :x2="calculo.area.x1" :y1="t.pos" :y2="t.pos" />
            <text :x="calculo.area.x0 - 8" :y="t.pos + 4" text-anchor="end">{{ t.rotulo }}</text>
          </g>
          <text v-for="(t, i) in calculo.ticksX" :key="`x${i}`" :x="t.pos" :y="altura - 8" text-anchor="middle">{{ t.rotulo }}</text>
        </g>
        <g aria-hidden="true">
          <rect v-for="(f, i) in calculo.faixas" :key="`f${i}`" class="faixa" :class="{ 'nao-validada': !f.validada }" :x="f.x" :y="f.y" :width="f.largura" :height="f.altura" rx="4" />
          <path class="linha" :d="calculo.linha" />
          <g v-for="p in calculo.pontos" :key="p.id">
            <circle v-if="p.corrigido" class="anel" :cx="p.x" :cy="p.y" r="8" />
            <circle class="ponto" :class="{ ultimo: p.ultimo }" :cx="p.x" :cy="p.y" :r="p.ultimo ? 5 : 4" />
          </g>
        </g>
      </svg>
      <div class="rodape-grafico">
        <BotaoPl variante="texto" :tamanho="40" icone="list" :aria-expanded="mostrarTabela ? 'true' : 'false'" :aria-controls="idTabela" @click="mostrarTabela = !mostrarTabela">{{ mostrarTabela ? 'Ocultar tabela' : 'Ver como tabela' }}</BotaoPl>
      </div>
      <table :id="idTabela" class="tabela" :class="{ 'sr-only': !mostrarTabela }">
        <caption>{{ titulo }}: valores registrados</caption>
        <thead>
          <tr><th scope="col">Data</th><th scope="col">Valor</th><th scope="col">Situação</th></tr>
        </thead>
        <tbody>
          <tr v-for="p in pontosTabela" :key="p.id">
            <td>{{ p.data }}</td>
            <td>{{ p.valor }}</td>
            <td>{{ p.corrigido ? 'Valor corrigido' : 'Valor original' }}</td>
          </tr>
        </tbody>
      </table>
    </template>
  </Cartao>
</template>

<script lang="ts">
import { markRaw } from 'vue'
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Cartao from '@/components/ui/Cartao.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import type { FaixaSerie, PontoSerie, SeriesResponse, TipoSerie } from '@/types/clinico'
import type { OpcaoUi } from '@/types/ui'
import { calcularGrafico, type GraficoCalculado, type PeriodoGrafico } from '@/utils/graficoSerie'
import { formatarData } from '@/utils/formatacao'
import { novoId } from '@/utils/ids'

const LARGURA_MAX = 760
const LARGURA_MIN = 260
const ALTURA_MAX = 300
const ALTURA_COMPACTA = 220

const NOME_METRICA: Record<TipoSerie, string> = { WEIGHT: 'peso', TEMPERATURE: 'temperatura', BCS: 'ECC' }
const TITULO: Record<TipoSerie, string> = { WEIGHT: 'Evolução do peso', TEMPERATURE: 'Evolução da temperatura', BCS: 'Evolução da condição corporal' }
const LEGENDA_FAIXA: Record<TipoSerie, string> = {
  WEIGHT: 'Faixa verde: referência da raça. Anel laranja: valor corrigido.',
  TEMPERATURE: 'Faixa verde: referência da espécie. Anel laranja: valor corrigido.',
  BCS: 'Faixa verde: ideal da escala. Anel laranja: valor corrigido.',
}
const STATUS: Record<string, string> = { WITHIN: 'dentro da faixa', ABOVE: 'acima da faixa', BELOW: 'abaixo da faixa', NO_REFERENCE: 'sem referência', NOT_COMPARABLE: 'sem referência comparável' }

/**
 * Cartão "Evolução do peso" (H2): linha + pontos sobre a faixa de referência, SVG feito à mão; o `viewBox` acompanha a largura do cartão (ResizeObserver, 260 a 760 px).
 * Toda a matemática está em `utils/graficoSerie.ts`. Acessível: `<title>`/`<desc>` e tabela equivalente (visualmente
 * oculta até "Ver como tabela"). A faixa só existe a partir da idade adulta (nos pontos filhotes não há banda).
 */
@Component({ components: { Cartao, BotaoPl, Carregando, EstadoErro, EstadoVazio, ControleSegmentado }, emits: ['update:tipo', 'update:periodo', 'repetir'] })
export default class GraficoPeso extends Vue {
  @Prop({ default: null }) readonly serie!: SeriesResponse | null
  @Prop({ default: 'WEIGHT' }) readonly tipo!: TipoSerie
  @Prop({ default: '1a' }) readonly periodo!: PeriodoGrafico
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  /** Dimensões do `viewBox`: acompanham a largura real do cartão (ResizeObserver), então o texto do SVG nunca encolhe no mobile. */
  largura = LARGURA_MAX
  altura = ALTURA_MAX
  private observador: ResizeObserver | null = null
  readonly idBase = novoId('grafico')
  readonly idTabela = novoId('grafico-tabela')
  mostrarTabela = false

  readonly opcoesTipo: OpcaoUi[] = [
    { valor: 'WEIGHT', rotulo: 'Peso' },
    { valor: 'TEMPERATURE', rotulo: 'Temperatura' },
    { valor: 'BCS', rotulo: 'ECC' },
  ]
  readonly opcoesPeriodo: OpcaoUi[] = [
    { valor: '6m', rotulo: '6 m' },
    { valor: '1a', rotulo: '1 a' },
    { valor: 'tudo', rotulo: 'Tudo' },
  ]

  mounted(): void {
    this.medir()
    if (typeof ResizeObserver !== 'undefined' && this.$el instanceof HTMLElement) {
      this.observador = markRaw(new ResizeObserver(() => this.medir()))
      this.observador.observe(this.$el)
    }
  }
  beforeUnmount(): void {
    this.observador?.disconnect()
    this.observador = null
  }
  /** Largura útil do cartão (sem o padding): fora do navegador (largura 0) mantém o tamanho padrão. */
  private medir(): void {
    const el = this.$el
    if (!(el instanceof HTMLElement) || el.clientWidth === 0) return
    const cs = getComputedStyle(el)
    const util = el.clientWidth - parseFloat(cs.paddingLeft || '0') - parseFloat(cs.paddingRight || '0')
    const largura = Math.round(Math.min(LARGURA_MAX, Math.max(LARGURA_MIN, util)))
    this.largura = largura
    this.altura = largura < 480 ? ALTURA_COMPACTA : ALTURA_MAX
  }

  get serieCarregada(): boolean {
    return this.serie !== null
  }
  get titulo(): string {
    return TITULO[this.tipo]
  }
  get nomeMetrica(): string {
    return NOME_METRICA[this.tipo]
  }
  get legenda(): string {
    return LEGENDA_FAIXA[this.tipo]
  }
  get pontos(): PontoSerie[] {
    return this.serie?.points ?? []
  }
  get faixas(): FaixaSerie[] {
    return this.serie?.referenceBand ?? []
  }
  get atual(): SeriesResponse['current'] {
    return this.serie?.current ?? null
  }
  get calculo(): GraficoCalculado {
    return calcularGrafico({ pontos: this.pontos, faixas: this.faixas, tipo: this.tipo, periodo: this.periodo, largura: this.largura, altura: this.altura })
  }
  private formatar(v: number): string {
    const n = new Intl.NumberFormat('pt-BR', this.tipo === 'BCS' ? { maximumFractionDigits: 0 } : { maximumFractionDigits: 1 }).format(v)
    return this.tipo === 'WEIGHT' ? `${n} kg` : this.tipo === 'TEMPERATURE' ? `${n} °C` : `ECC ${n}`
  }
  get valorAtual(): string {
    return this.atual ? this.formatar(this.atual.value) : ''
  }
  get apoioAtual(): string {
    if (!this.atual) return ''
    return `${formatarData(this.atual.eventAt)} · ${STATUS[this.atual.referenceStatus] ?? 'sem referência'}`
  }
  get descricao(): string {
    const p = this.calculo.pontos
    if (p.length === 0) return 'Sem valores registrados.'
    const primeiro = p[0]
    const ultimo = p[p.length - 1]
    return `Gráfico de linha com ${p.length} valores de ${this.nomeMetrica}. Primeiro: ${primeiro.rotulo}. Último: ${ultimo.rotulo}.`
  }
  get pontosTabela(): { id: string; data: string; valor: string; corrigido: boolean }[] {
    const datas = new Map(this.pontos.map((p) => [p.measurementId, p.eventAt]))
    return [...this.calculo.pontos]
      .reverse()
      .map((p) => ({ id: p.id, data: formatarData(datas.get(p.id) ?? ''), valor: this.formatar(p.valor), corrigido: p.corrigido }))
  }
}
</script>

<style scoped>
.atual { display: flex; flex-direction: column; align-items: flex-end; }
.atual-valor { font-size: var(--fs-value-lg); line-height: 1.1; }
.atual-apoio { font-size: var(--fs-small); color: var(--color-ink-3); }
.controles { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 12px; }
.legenda { font-size: var(--fs-small); color: var(--color-ink-2); margin: 0 0 8px; }
.grafico { width: 100%; height: auto; display: block; }
.grade line { stroke: var(--color-line); stroke-width: 1; }
.grade text { fill: var(--color-ink-3); font-size: 12px; font-family: var(--font-body); }
.faixa { fill: var(--color-pine-light); stroke: var(--color-pine-line); stroke-dasharray: 4 3; stroke-width: 1; opacity: 0.85; }
.faixa.nao-validada { opacity: 0.5; }
.linha { fill: none; stroke: var(--color-pine); stroke-width: 2.5; stroke-linejoin: round; stroke-linecap: round; }
.ponto { fill: var(--color-surface); stroke: var(--color-pine); stroke-width: 2; }
.ponto.ultimo { fill: var(--color-pine); }
.anel { fill: none; stroke: var(--color-terracotta); stroke-width: 2.5; }
.rodape-grafico { display: flex; justify-content: flex-end; }
.tabela { width: 100%; border-collapse: collapse; font-size: var(--fs-support); margin-top: 8px; }
.tabela caption { text-align: left; font-weight: 700; padding-bottom: 6px; }
.tabela th, .tabela td { text-align: left; padding: 8px 6px; border-bottom: 1px solid var(--color-line); }
@media (max-width: 899px) { .controles { gap: 8px; } }
</style>
