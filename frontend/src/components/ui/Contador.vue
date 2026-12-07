<template>
  <div class="contador">
    <div class="texto">
      <span class="rotulo">{{ rotulo }}</span>
      <span v-if="apoio" class="apoio">{{ apoio }}</span>
    </div>
    <div class="comandos">
      <button type="button" class="redondo" :class="`t-${tamanho}`" :aria-label="rotuloDiminuir || `Diminuir ${rotulo.toLowerCase()}`" :aria-disabled="noMinimo ? 'true' : undefined" @click="alterar(-passo)">
        <Icone nome="minus" :tamanho="22" />
      </button>
      <span class="valor" aria-live="polite" aria-atomic="true">{{ modelValue === null ? '--' : modelValue }}</span>
      <button type="button" class="redondo" :class="`t-${tamanho}`" :aria-label="rotuloAumentar || `Aumentar ${rotulo.toLowerCase()}`" :aria-disabled="noMaximo ? 'true' : undefined" @click="alterar(passo)">
        <Icone nome="plus" :tamanho="22" />
      </button>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'

/** Stepper (+/−), ex.: condição corporal 1 a 9. v-model numérico; `null` mostra "--". */
@Component({ components: { Icone }, emits: ['update:modelValue'] })
export default class Contador extends Vue {
  @Prop({ default: null }) readonly modelValue!: number | null
  @Prop({ required: true }) readonly rotulo!: string
  /** Texto de apoio, ex.: "Ideal: 4 a 5 de 9". */
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ default: 1 }) readonly min!: number
  @Prop({ default: 9 }) readonly max!: number
  @Prop({ default: 1 }) readonly passo!: number
  /** Diâmetro dos botões (56 no mobile, 48 no portal). */
  @Prop({ default: 48 }) readonly tamanho!: 48 | 56
  @Prop({ default: '' }) readonly rotuloDiminuir!: string
  @Prop({ default: '' }) readonly rotuloAumentar!: string

  get noMinimo(): boolean {
    return this.modelValue !== null && this.modelValue <= this.min
  }
  get noMaximo(): boolean {
    return this.modelValue !== null && this.modelValue >= this.max
  }

  alterar(delta: number): void {
    if (this.modelValue === null) {
      this.$emit('update:modelValue', this.min)
      return
    }
    const novo = Math.min(this.max, Math.max(this.min, this.modelValue + delta))
    if (novo !== this.modelValue) this.$emit('update:modelValue', novo)
  }
}
</script>

<style scoped>
.contador { display: flex; align-items: center; justify-content: space-between; gap: 16px; }
.texto { display: flex; flex-direction: column; min-width: 0; }
.rotulo { font-size: var(--fs-lead); font-weight: 700; }
.apoio { font-size: var(--fs-small); color: var(--color-ink-3); }
.comandos { display: flex; align-items: center; gap: 10px; flex: none; }
.redondo { display: inline-flex; align-items: center; justify-content: center; border: 0; border-radius: 50%; background: var(--color-sand); color: var(--color-ink); }
.t-48 { width: 44px; height: 44px; }
.t-56 { width: 48px; height: 48px; }
.redondo[aria-disabled='true'] { color: var(--color-ink-3); cursor: not-allowed; }
.valor { min-width: 36px; text-align: center; font-family: var(--font-display); font-weight: var(--display-weight); font-size: var(--fs-value-lg); line-height: 1; font-variant-numeric: tabular-nums; }
</style>
