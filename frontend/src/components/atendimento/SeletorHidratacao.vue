<template>
  <div class="hidratacao">
    <h3 id="hid-titulo" class="titulo">Hidratação</h3>
    <ControleSegmentado :model-value="nivel" :opcoes="opcoesNivel" rotulo="Nível de hidratação" @update:model-value="escolherNivel" />
    <template v-if="nivel">
      <CampoSelect
        v-if="faixasDoNivelAtual.length > 1"
        :model-value="faixaId"
        rotulo="Faixa de desidratação"
        :opcoes="opcoesFaixa"
        @update:model-value="escolherFaixa"
      />
      <p v-if="faixaAtual" class="sinais-ref">
        <strong>{{ percentualFormatado }}</strong> · {{ faixaAtual.signs }}
      </p>
      <p v-if="faixaAtual && ehChoque" class="aviso-choque" role="note">
        Faixa de choque: o sistema nunca sugere este valor. Ele só vale por escolha sua.
      </p>
      <fieldset class="sinais">
        <legend>Sinais observados</legend>
        <CampoSelect :model-value="sinais.skinTurgor" rotulo="Turgor da pele" :opcoes="OPCOES_TURGOR" @update:model-value="mudarSinal('skinTurgor', $event)" />
        <CampoSelect :model-value="sinais.mucousMembranes" rotulo="Mucosas" :opcoes="OPCOES_MUCOSAS" @update:model-value="mudarSinal('mucousMembranes', $event)" />
        <CampoSelect :model-value="sinais.enophthalmos ? 'SIM' : 'NAO'" rotulo="Olhos afundados (enoftalmia)" :opcoes="OPCOES_SIM_NAO" @update:model-value="mudarSinal('enophthalmos', $event)" />
      </fieldset>
    </template>
    <p v-if="limite" class="mensagem-erro" role="alert"><Icone nome="alert-octagon" :tamanho="20" /><span>{{ limite }}</span></p>
    <p v-else-if="erro" class="mensagem-erro aviso" role="alert"><Icone nome="alert-triangle" :tamanho="18" /><span>{{ erro }}</span></p>
    <p v-if="salvo" class="salvo"><Icone nome="check-circle" :tamanho="16" /> {{ salvo }}</p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue, Watch } from 'vue-facing-decorator'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import Icone from '@/components/ui/Icone.vue'
import type { OpcaoUi } from '@/types/ui'
import type { ReferenciaHidratacao } from '@/types/catalogo'
import {
  ROTULO_NIVEL_HIDRATACAO,
  ehFaixaDeChoque,
  faixaPadraoDoNivel,
  faixasDoNivel,
  percentualDaFaixa,
  sinaisPadraoDaFaixa,
  type NivelHidratacao,
  type SinaisHidratacao,
} from '@/utils/afericao'
import { formatarNumero } from '@/utils/formatacao'

export interface EscolhaHidratacao {
  percentual: number
  faixaCode: string
  sinais: SinaisHidratacao
}

const OPCOES_TURGOR: OpcaoUi[] = [
  { valor: 'NORMAL', rotulo: 'Normal' },
  { valor: 'DECREASED', rotulo: 'Diminuído' },
  { valor: 'MARKEDLY_DECREASED', rotulo: 'Muito diminuído' },
]
const OPCOES_MUCOSAS: OpcaoUi[] = [
  { valor: 'MOIST', rotulo: 'Úmidas' },
  { valor: 'TACKY', rotulo: 'Pegajosas' },
  { valor: 'DRY', rotulo: 'Secas' },
]
const OPCOES_SIM_NAO: OpcaoUi[] = [
  { valor: 'NAO', rotulo: 'Não' },
  { valor: 'SIM', rotulo: 'Sim' },
]

/**
 * Hidratação (tela 1B): 4 níveis visuais (Normal, Leve, Moderada, Intensa) mapeados para as 6 faixas da API
 * (`hydrationReferences`, VET-25). Cada nível usa a primeira faixa que não é choque; níveis com mais de uma
 * faixa mostram um seletor. O percentual enviado é o ponto médio da faixa e os sinais (turgor, mucosas,
 * enoftalmia) começam pela regra da faixa e podem ser ajustados. Emite `escolher` a cada mudança.
 */
@Component({ components: { ControleSegmentado, CampoSelect, Icone }, emits: ['escolher'] })
export default class SeletorHidratacao extends Vue {
  @Prop({ required: true }) readonly faixas!: ReferenciaHidratacao[]
  /** Mensagem de limite rígido (422) da última tentativa. */
  @Prop({ default: '' }) readonly limite!: string
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: '' }) readonly salvo!: string

  nivel: NivelHidratacao | null = null
  faixaId = ''
  sinais: SinaisHidratacao = sinaisPadraoDaFaixa(null)

  readonly OPCOES_TURGOR = OPCOES_TURGOR
  readonly OPCOES_MUCOSAS = OPCOES_MUCOSAS
  readonly OPCOES_SIM_NAO = OPCOES_SIM_NAO

  get opcoesNivel(): OpcaoUi[] {
    return (Object.keys(ROTULO_NIVEL_HIDRATACAO) as NivelHidratacao[]).map((n) => ({ valor: n, rotulo: ROTULO_NIVEL_HIDRATACAO[n], desabilitada: faixasDoNivel(this.faixas, n).length === 0 }))
  }
  get faixasDoNivelAtual(): ReferenciaHidratacao[] {
    return this.nivel ? faixasDoNivel(this.faixas, this.nivel) : []
  }
  get opcoesFaixa(): OpcaoUi[] {
    return this.faixasDoNivelAtual.map((f) => ({
      valor: f.id,
      rotulo: `${formatarNumero(f.minPercent)} a ${formatarNumero(f.maxPercent)} %${ehFaixaDeChoque(f) ? ' (choque)' : ''}`,
    }))
  }
  get faixaAtual(): ReferenciaHidratacao | null {
    return this.faixas.find((f) => f.id === this.faixaId) ?? null
  }
  get ehChoque(): boolean {
    return this.faixaAtual ? ehFaixaDeChoque(this.faixaAtual) : false
  }
  get percentualFormatado(): string {
    return this.faixaAtual ? `${formatarNumero(percentualDaFaixa(this.faixaAtual))} %` : ''
  }

  escolherNivel(valor: string): void {
    const n = valor as NivelHidratacao
    const faixa = faixaPadraoDoNivel(this.faixas, n)
    if (!faixa) return
    this.nivel = n
    this.faixaId = faixa.id
    this.sinais = sinaisPadraoDaFaixa(faixa.rule)
    this.emitir()
  }

  escolherFaixa(id: string): void {
    const f = this.faixas.find((x) => x.id === id)
    if (!f) return
    this.faixaId = f.id
    // Choque não tem regra: mantém os sinais já marcados.
    if (f.rule) this.sinais = sinaisPadraoDaFaixa(f.rule)
    this.emitir()
  }

  mudarSinal(campo: 'skinTurgor' | 'mucousMembranes' | 'enophthalmos', valor: string): void {
    const novo: SinaisHidratacao = { ...this.sinais }
    if (campo === 'enophthalmos') novo.enophthalmos = valor === 'SIM'
    else if (campo === 'skinTurgor') novo.skinTurgor = valor as SinaisHidratacao['skinTurgor']
    else novo.mucousMembranes = valor as SinaisHidratacao['mucousMembranes']
    this.sinais = novo
    this.emitir()
  }

  private emitir(): void {
    const f = this.faixaAtual
    if (!f) return
    this.$emit('escolher', { percentual: percentualDaFaixa(f), faixaCode: f.code, sinais: this.sinais } satisfies EscolhaHidratacao)
  }

  @Watch('faixas')
  aoMudarFaixas(): void {
    if (this.nivel && !this.faixaAtual) {
      this.nivel = null
      this.faixaId = ''
    }
  }
}
</script>

<style scoped>
.hidratacao { display: flex; flex-direction: column; gap: 14px; }
.titulo { font-size: var(--fs-lead); font-weight: 700; margin: 0; }
.sinais-ref { font-size: var(--fs-support); color: var(--color-ink-2); }
.aviso-choque { padding: 10px 14px; border-radius: 14px; background: var(--color-warning-bg); color: var(--color-warning); font-size: var(--fs-support); font-weight: 700; }
.sinais { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; border: 0; padding: 0; margin: 0; }
.sinais legend { font-size: var(--fs-support); font-weight: 700; padding: 0; margin-bottom: 8px; }
.mensagem-erro { display: flex; align-items: flex-start; gap: 8px; font-size: 15px; font-weight: 700; color: var(--color-critical); }
.mensagem-erro.aviso { color: var(--color-warning); font-size: 14px; }
.salvo { display: flex; align-items: center; gap: 6px; font-size: var(--fs-small); color: var(--color-pine-dark); }
</style>
