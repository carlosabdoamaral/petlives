<template>
  <component :is="tag" class="cartao" :class="variante" :aria-labelledby="titulo ? idTitulo : undefined">
    <header v-if="titulo || $slots.acoes" class="topo">
      <h2 v-if="titulo" :id="idTitulo">{{ titulo }}</h2>
      <div v-if="$slots.acoes" class="acoes"><slot name="acoes" /></div>
    </header>
    <slot />
  </component>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { novoId } from '@/utils/ids'

/**
 * Cartão de superfície branca, sem borda, separado por sombra.
 * - `secao` (padrão): raio 28, padding `--card-padding` (28/32); lista dentro usa linhas com `border-bottom: 1px solid var(--color-line)`.
 * - `cabecalho`: raio 28, padding 32 (cabeçalho da ficha).
 * - `resumo`: raio 24, padding 22/24 (cartões de KPI; prefira `CartaoResumo`).
 * `titulo` renderiza o H2 de 24 px; slot `acoes` fica à direita do título.
 */
@Component
export default class Cartao extends Vue {
  @Prop({ default: 'secao' }) readonly variante!: 'secao' | 'cabecalho' | 'resumo'
  @Prop({ default: '' }) readonly titulo!: string
  @Prop({ default: 'section' }) readonly tag!: string
  readonly idTitulo = novoId('cartao')
}
</script>

<style scoped>
.cartao { background: var(--color-surface); box-shadow: var(--shadow-card); min-width: 0; }
.secao { border-radius: var(--radius-card); padding: var(--card-padding); }
.cabecalho { border-radius: var(--radius-card); padding: 32px; }
.resumo { border-radius: var(--radius-kpi); padding: 22px 24px; display: flex; flex-direction: column; gap: 6px; }
.topo { display: flex; justify-content: space-between; align-items: center; gap: 12px; margin-bottom: 8px; flex-wrap: wrap; }
.topo h2 { margin: 0; }
@media (max-width: 899px) {
  .secao { padding: 20px 20px 12px; }
  .cabecalho { padding: 20px; }
}
</style>
