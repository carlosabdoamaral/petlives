<template>
  <div class="carregando" :class="variante" role="status" aria-busy="true" aria-live="polite">
    <span class="sr-only">Carregando…</span>
    <div v-for="n in quantidade" :key="n" class="bloco" :style="{ width: larguras[(n - 1) % larguras.length] }" aria-hidden="true" />
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'

/**
 * Esqueleto de carregamento (blocos areia, sem brilho com movimento reduzido), `aria-busy="true"`.
 * `linhas`: faixas de texto/linha de lista; `cartao`: blocos altos (cartões de resumo).
 */
@Component
export default class Carregando extends Vue {
  @Prop({ default: 'linhas' }) readonly variante!: 'linhas' | 'cartao'
  @Prop({ default: 4 }) readonly quantidade!: number
  readonly larguras = ['100%', '88%', '94%', '76%']
}
</script>

<style scoped>
.carregando { display: flex; flex-direction: column; gap: 14px; padding: 4px 0; }
.bloco { height: 22px; border-radius: 11px; background: var(--color-sand); }
.cartao { flex-direction: row; flex-wrap: wrap; }
.cartao .bloco { flex: 1 1 240px; width: auto !important; height: 140px; border-radius: var(--radius-kpi); }
@media (prefers-reduced-motion: no-preference) {
  .bloco { background: linear-gradient(90deg, var(--color-sand) 0%, var(--color-sand-light) 50%, var(--color-sand) 100%); background-size: 200% 100%; animation: brilho 1.6s ease-in-out infinite; }
  @keyframes brilho { from { background-position: 100% 0; } to { background-position: -100% 0; } }
}
</style>
