<template>
  <div class="hidratacao">
    <h3 id="hid-titulo" class="titulo">Hidratação</h3>

    <fieldset class="sinais" :disabled="registrada">
      <legend>Sinais observados (deixe "Não avaliado" no que não examinou)</legend>
      <CampoSelect :model-value="sinais.skinTurgor ?? ''" rotulo="Turgor da pele" :opcoes="OPCOES_TURGOR" :desabilitado="registrada" @update:model-value="mudarSinal('skinTurgor', $event)" />
      <CampoSelect :model-value="sinais.mucousMembranes ?? ''" rotulo="Mucosas" :opcoes="OPCOES_MUCOSAS" :desabilitado="registrada" @update:model-value="mudarSinal('mucousMembranes', $event)" />
      <CampoSelect :model-value="valorEnoftalmia" rotulo="Olhos afundados (enoftalmia)" :opcoes="OPCOES_ENOFTALMIA" :desabilitado="registrada" @update:model-value="mudarSinal('enophthalmos', $event)" />
      <CampoTexto
        :model-value="crtTexto"
        rotulo="TPC medido (s)"
        inputmode="decimal"
        apoio="Opcional: preencha só se mediu."
        :erro="erroCrt"
        :desabilitado="registrada"
        @update:model-value="mudarCrt"
      />
    </fieldset>

    <p v-if="temSinal" class="sugestao" role="status">
      <template v-if="sugestao">
        <strong>Sugestão pelos sinais marcados:</strong> {{ ROTULO_NIVEL_HIDRATACAO[nivelDaFaixa(sugestao)] }} ({{ formatarNumero(sugestao.minPercent) }} a {{ formatarNumero(sugestao.maxPercent) }} %).
        A escolha é sua.
        <button v-if="!registrada" type="button" class="aplicar" @click="aplicarSugestao">Escolher esta faixa</button>
      </template>
      <template v-else>Sem sugestão para estes sinais. Informe o TPC, se medido, ou escolha o nível pela sua avaliação.</template>
    </p>

    <ControleSegmentado :model-value="nivel" :opcoes="opcoesNivel" rotulo="Nível de hidratação" @update:model-value="escolherNivel" />
    <template v-if="nivel">
      <CampoSelect
        v-if="faixasDoNivelAtual.length > 1"
        :model-value="faixaId"
        rotulo="Faixa de desidratação"
        :opcoes="opcoesFaixa"
        :desabilitado="registrada"
        @update:model-value="escolherFaixa"
      />
      <p v-if="faixaAtual" class="sinais-ref">
        <strong>{{ percentualFormatado }}</strong> · {{ faixaAtual.signs }}
      </p>
      <p v-if="faixaAtual && ehChoque" class="aviso-choque" role="note">
        Faixa de choque: o sistema nunca sugere este valor. Ele só vale por escolha sua.
      </p>
    </template>

    <div class="confirmar">
      <BotaoPl variante="tonal" :tamanho="44" :desabilitado="!podeConfirmar" :carregando="gravando" @click="confirmar">Registrar hidratação</BotaoPl>
      <p v-if="registrada" class="apoio">Hidratação registrada. Para alterar, corrija a aferição informando o motivo.</p>
      <p v-else-if="!nivel" class="apoio">Escolha o nível e confirme. Nada é gravado antes disso.</p>
    </div>

    <p v-if="limite" class="mensagem-erro" role="alert"><Icone nome="alert-octagon" :tamanho="20" /><span>{{ limite }}</span></p>
    <p v-else-if="erro" class="mensagem-erro aviso" role="alert"><Icone nome="alert-triangle" :tamanho="18" /><span>{{ erro }}</span></p>
    <p v-if="salvo" class="salvo"><Icone nome="check-circle" :tamanho="16" /> {{ salvo }}</p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue, Watch } from 'vue-facing-decorator'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import type { OpcaoUi } from '@/types/ui'
import type { ReferenciaHidratacao } from '@/types/catalogo'
import {
  INTERVALO_NIVEL_HIDRATACAO,
  ROTULO_NIVEL_HIDRATACAO,
  SINAIS_NAO_AVALIADOS,
  ehFaixaDeChoque,
  faixaPadraoDoNivel,
  faixasDoNivel,
  nivelDaFaixa,
  percentualDaFaixa,
  sugerirFaixa,
  type NivelHidratacao,
  type SinaisHidratacao,
} from '@/utils/afericao'
import { formatarNumero, lerDecimal } from '@/utils/formatacao'

export interface EscolhaHidratacao {
  percentual: number
  faixaCode: string
  /** Só os sinais que o veterinário marcou (`null` = não avaliado). */
  sinais: SinaisHidratacao
}

const NAO_AVALIADO: OpcaoUi = { valor: '', rotulo: 'Não avaliado' }
const OPCOES_TURGOR: OpcaoUi[] = [
  NAO_AVALIADO,
  { valor: 'NORMAL', rotulo: 'Normal' },
  { valor: 'DECREASED', rotulo: 'Diminuído' },
  { valor: 'MARKEDLY_DECREASED', rotulo: 'Muito diminuído' },
]
const OPCOES_MUCOSAS: OpcaoUi[] = [
  NAO_AVALIADO,
  { valor: 'MOIST', rotulo: 'Úmidas' },
  { valor: 'TACKY', rotulo: 'Pegajosas' },
  { valor: 'DRY', rotulo: 'Secas' },
]
const OPCOES_ENOFTALMIA: OpcaoUi[] = [NAO_AVALIADO, { valor: 'NAO', rotulo: 'Não' }, { valor: 'SIM', rotulo: 'Sim' }]

/**
 * Hidratação (tela 1B, VET-25, REV-02 e REV-03). O veterinário marca os sinais que observou (nenhum tem valor
 * padrão: "Não avaliado"), o sistema sugere a faixa pelos sinais e o veterinário escolhe o nível (Sem
 * desidratação detectável, Leve, Moderada, Grave, Choque) sobre as 6 faixas da API. O TPC é um campo próprio e
 * opcional. Nada é gravado ao tocar: `escolher` só informa o rascunho; `confirmar` (botão "Registrar
 * hidratação") pede ao pai uma única aferição.
 */
@Component({ components: { ControleSegmentado, CampoSelect, CampoTexto, BotaoPl, Icone }, emits: ['escolher', 'confirmar'] })
export default class SeletorHidratacao extends Vue {
  @Prop({ required: true }) readonly faixas!: ReferenciaHidratacao[]
  /** Mensagem de limite rígido (422) da última tentativa. */
  @Prop({ default: '' }) readonly limite!: string
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: '' }) readonly salvo!: string
  /** A aferição está sendo enviada. */
  @Prop({ type: Boolean, default: false }) readonly gravando!: boolean
  /** Já registrada neste atendimento: o seletor trava (mudança é correção, com motivo). */
  @Prop({ type: Boolean, default: false }) readonly registrada!: boolean

  nivel: NivelHidratacao | null = null
  faixaId = ''
  sinais: SinaisHidratacao = { ...SINAIS_NAO_AVALIADOS }
  crtTexto = ''
  erroCrt = ''

  readonly OPCOES_TURGOR = OPCOES_TURGOR
  readonly OPCOES_MUCOSAS = OPCOES_MUCOSAS
  readonly OPCOES_ENOFTALMIA = OPCOES_ENOFTALMIA
  readonly ROTULO_NIVEL_HIDRATACAO = ROTULO_NIVEL_HIDRATACAO
  readonly nivelDaFaixa = nivelDaFaixa
  readonly formatarNumero = formatarNumero

  get opcoesNivel(): OpcaoUi[] {
    return (Object.keys(ROTULO_NIVEL_HIDRATACAO) as NivelHidratacao[]).map((n) => ({
      valor: n,
      rotulo: `${ROTULO_NIVEL_HIDRATACAO[n]} (${INTERVALO_NIVEL_HIDRATACAO[n].replace(' (só por escolha do veterinário)', '')})`,
      desabilitada: faixasDoNivel(this.faixas, n).length === 0,
    }))
  }
  get valorEnoftalmia(): string {
    return this.sinais.enophthalmos === null ? '' : this.sinais.enophthalmos ? 'SIM' : 'NAO'
  }
  get temSinal(): boolean {
    const s = this.sinais
    return s.skinTurgor !== null || s.mucousMembranes !== null || s.enophthalmos !== null || s.crtSeconds !== null
  }
  get sugestao(): ReferenciaHidratacao | null {
    return sugerirFaixa(this.sinais, this.faixas)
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
  get podeConfirmar(): boolean {
    return !this.registrada && !this.gravando && this.faixaAtual !== null && this.erroCrt === ''
  }

  escolherNivel(valor: string): void {
    if (this.registrada) return
    const n = valor as NivelHidratacao
    const faixa = faixaPadraoDoNivel(this.faixas, n)
    if (!faixa) return
    this.nivel = n
    this.faixaId = faixa.id
    this.informarRascunho()
  }

  escolherFaixa(id: string): void {
    const f = this.faixas.find((x) => x.id === id)
    if (!f || this.registrada) return
    this.faixaId = f.id
    this.informarRascunho()
  }

  aplicarSugestao(): void {
    const f = this.sugestao
    if (!f) return
    this.nivel = nivelDaFaixa(f)
    this.faixaId = f.id
    this.informarRascunho()
  }

  mudarSinal(campo: 'skinTurgor' | 'mucousMembranes' | 'enophthalmos', valor: string): void {
    const novo: SinaisHidratacao = { ...this.sinais }
    if (campo === 'enophthalmos') novo.enophthalmos = valor === '' ? null : valor === 'SIM'
    else if (campo === 'skinTurgor') novo.skinTurgor = valor === '' ? null : (valor as NonNullable<SinaisHidratacao['skinTurgor']>)
    else novo.mucousMembranes = valor === '' ? null : (valor as NonNullable<SinaisHidratacao['mucousMembranes']>)
    this.sinais = novo
    this.informarRascunho()
  }

  mudarCrt(texto: string): void {
    this.crtTexto = texto
    const n = lerDecimal(texto)
    if (texto.trim() === '') {
      this.erroCrt = ''
      this.sinais = { ...this.sinais, crtSeconds: null }
    } else if (n === null || n <= 0) {
      this.erroCrt = 'O TPC precisa ser um número em segundos.'
      this.sinais = { ...this.sinais, crtSeconds: null }
    } else {
      this.erroCrt = ''
      this.sinais = { ...this.sinais, crtSeconds: n }
    }
    this.informarRascunho()
  }

  /** Rascunho local (não grava): o pai guarda para salvar ao finalizar se o veterinário não confirmou. */
  private informarRascunho(): void {
    this.$emit('escolher', this.erroCrt === '' ? this.montar() : null)
  }

  private montar(): EscolhaHidratacao | null {
    const f = this.faixaAtual
    if (!f) return null
    return { percentual: percentualDaFaixa(f), faixaCode: f.code, sinais: { ...this.sinais } }
  }

  confirmar(): void {
    if (!this.podeConfirmar) return
    const e = this.montar()
    if (e) this.$emit('confirmar', e)
  }

  @Watch('faixas')
  aoMudarFaixas(): void {
    if (this.nivel && !this.faixaAtual) {
      this.nivel = null
      this.faixaId = ''
      this.informarRascunho()
    }
  }
}
</script>

<style scoped>
.hidratacao { display: flex; flex-direction: column; gap: 14px; }
.titulo { font-size: var(--fs-lead); font-weight: 700; margin: 0; }
.sinais-ref { font-size: var(--fs-support); color: var(--color-ink-2); }
.sugestao { margin: 0; padding: 10px 14px; border-radius: 14px; background: var(--color-info-bg); color: var(--color-ink); font-size: var(--fs-support); }
.aplicar { margin-left: 6px; min-height: var(--touch-min); padding: 0 8px; border: 0; background: none; color: var(--color-pine-dark); font-weight: 700; text-decoration: underline; cursor: pointer; }
.aviso-choque { padding: 10px 14px; border-radius: 14px; background: var(--color-warning-bg); color: var(--color-warning); font-size: var(--fs-support); font-weight: 700; }
.sinais { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(180px, 100%), 1fr)); gap: 12px; border: 0; padding: 0; margin: 0; }
.sinais legend { font-size: var(--fs-support); font-weight: 700; padding: 0; margin-bottom: 8px; }
.confirmar { display: flex; flex-direction: column; align-items: flex-start; gap: 6px; }
.apoio { margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); }
.mensagem-erro { display: flex; align-items: flex-start; gap: 8px; font-size: 15px; font-weight: 700; color: var(--color-critical); }
.mensagem-erro.aviso { color: var(--color-warning); font-size: 14px; }
.salvo { display: flex; align-items: center; gap: 6px; font-size: var(--fs-small); color: var(--color-pine-dark); }
</style>
