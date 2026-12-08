<template>
  <nav v-if="migalhas.length" class="migalhas" aria-label="Você está em">
    <ol>
      <li v-for="(m, i) in migalhas" :key="i">
        <RouterLink v-if="m.para" :to="m.para">{{ m.rotulo }}</RouterLink>
        <span v-else aria-current="page">{{ m.rotulo }}</span>
        <span v-if="i < migalhas.length - 1" class="sep" aria-hidden="true">›</span>
      </li>
    </ol>
  </nav>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import type { MigalhaUi } from '@/types/ui'

/** Trilha de navegação ("Animais › Thor"): a última migalha é a página atual (`aria-current`). Compartilhada por `CabecalhoPagina` e pela ficha do animal. */
@Component({ components: { RouterLink } })
export default class Migalhas extends Vue {
  @Prop({ default: () => [] }) readonly migalhas!: MigalhaUi[]
}
</script>

<style scoped>
.migalhas ol { display: flex; flex-wrap: wrap; list-style: none; margin: 0; padding: 0; font-size: var(--fs-support); color: var(--color-ink-3); }
.migalhas .sep { margin: 0 6px; }
.migalhas li { display: inline-flex; align-items: center; }
/* Alvo de toque de 44 px por área invisível (pseudo-elemento), sem engordar a linha da trilha. */
.migalhas a { position: relative; color: var(--color-ink-3); }
.migalhas a::after { content: ''; position: absolute; inset: -14px -6px; }
.migalhas [aria-current] { color: var(--color-ink); font-weight: 700; }
</style>
