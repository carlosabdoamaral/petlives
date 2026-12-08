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
 * - `secao` (padrão): raio `--radius-card`, padding `--card-padding` (20/24; 16 no mobile); lista dentro usa linhas com `border-bottom: 1px solid var(--color-line)`.
 * - `cabecalho`: raio `--radius-card`, padding 24 (cabeçalho da ficha).
 * - `resumo`: raio `--radius-kpi`, padding 16/20 (cartões de KPI; prefira `CartaoResumo`).
 * `titulo` renderiza o H2 (`--fs-h2`); slot `acoes` fica à direita do título.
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
.cabecalho { border-radius: var(--radius-card); padding: 24px; }
.resumo { border-radius: var(--radius-kpi); padding: 16px 20px; display: flex; flex-direction: column; gap: 4px; }
.topo { display: flex; justify-content: space-between; align-items: center; gap: 8px 12px; margin-bottom: 8px; flex-wrap: wrap; }
.topo h2 { margin: 0; }
@media (max-width: 899px) {
  .cabecalho { padding: 16px; }
  .resumo { padding: 14px 16px; }
}
</style>
