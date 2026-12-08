<template>
  <Cartao variante="resumo" tag="section">
    <div class="rotulo">
      <span class="icone-quadro"><Icone :nome="icone" :tamanho="20" /></span>
      <span>{{ rotulo }}</span>
    </div>
    <div class="valor">{{ valor }}</div>
    <div v-if="apoio" class="apoio">{{ apoio }}</div>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Cartao from './Cartao.vue'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'

/** Cartão de resumo (KPI) do painel: ícone 36×36, rótulo, número em display (`--fs-kpi`) e apoio de 14 px. */
@Component({ components: { Cartao, Icone } })
export default class CartaoResumo extends Vue {
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ required: true }) readonly valor!: string | number
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ required: true }) readonly icone!: NomeIcone
}
</script>

<style scoped>
.rotulo { display: flex; align-items: center; gap: 10px; font-size: var(--fs-support); color: var(--color-ink-2); }
.icone-quadro { width: 32px; height: 32px; border-radius: var(--radius-icon); background: var(--color-pine-light); color: var(--color-pine-dark); display: flex; align-items: center; justify-content: center; flex: none; }
.valor { font-family: var(--font-display); letter-spacing: var(--display-tracking); font-weight: var(--display-weight); font-size: var(--fs-kpi); line-height: 1.05; font-variant-numeric: tabular-nums; }
.apoio { font-size: var(--fs-support); color: var(--color-ink-3); }
</style>
